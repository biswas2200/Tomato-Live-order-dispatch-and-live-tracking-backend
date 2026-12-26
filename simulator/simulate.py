"""Simulates a busy city against a running backend, through the public API only.

Riders move, send their position every 5 seconds and answer offers. Customers
order and pay. Outlets cook. Some customers watch the live stream.

Exits with 1 when an order had two riders, a rider carried too much, or a
finished run does not add up. Needs EVAL_ENABLED=true and the webhook secret.
"""

import argparse
import asyncio
import collections
import hashlib
import hmac
import json
import os
import random
import sys
import time
import uuid

import httpx

METRES_PER_DEGREE = 111_195


class City:
    def __init__(self, options, http):
        self.options = options
        self.http = http
        self.started = time.monotonic()
        self.riders_of = collections.defaultdict(set)  # order -> riders whose accept succeeded
        self.carrying = collections.Counter()
        self.problems = []
        self.counts = collections.Counter()
        self.times = collections.defaultdict(list)
        self.streams = collections.Counter()
        self.ready_at = {}
        self.random = random.Random(options.seed)

    async def call(self, name, method, path, token=None, **rest):
        headers = rest.pop("headers", {})
        if token:
            headers["Authorization"] = "Bearer " + token
        begin = time.monotonic()
        try:
            response = await self.http.request(method, path, headers=headers, **rest)
        except httpx.HTTPError as error:
            self.counts[f"{name}: {type(error).__name__}"] += 1
            return None
        self.times[name].append(time.monotonic() - begin)
        if response.status_code >= 500:
            self.counts[f"{name}: HTTP {response.status_code}"] += 1
        return response

    # Customers and outlets

    async def order(self, number, customer, outlet):
        await asyncio.sleep(self.random.uniform(0, self.options.duration))
        near = self.options.near
        total = self.random.randint(100, 999)
        body = {
            "restaurant_id": outlet["id"],
            "items": [{"name": "meal", "price": total, "quantity": 1}],
            "dropoff": {"lat": near[0] + self.random.uniform(-0.03, 0.03),
                        "lng": near[1] + self.random.uniform(-0.03, 0.03)},
        }
        created = await self.call("create order", "POST", "/api/orders", customer["token"], json=body,
                                  headers={"Idempotency-Key": str(uuid.uuid4())})
        if created is None or created.status_code != 201:
            self.counts["orders not created"] += 1
            return None
        order = created.json()["id"]
        watcher = None
        if number < self.options.watchers:
            watcher = asyncio.create_task(self.watch(order, customer["token"]))
        await self.pay(order, total)
        await self.move(order, outlet["token"], "ACCEPTED")
        await asyncio.sleep(self.random.uniform(1, 3))
        if await self.move(order, outlet["token"], "READY"):
            self.ready_at[order] = time.monotonic()
        return order, customer, watcher

    async def pay(self, order, total):
        event = {"id": "evt_" + uuid.uuid4().hex, "type": "payment.succeeded",
                 "data": {"order_id": order, "amount": total}}
        raw = json.dumps(event).encode()
        now = str(int(time.time()))
        signature = hmac.new(self.options.secret.encode(), now.encode() + b"." + raw, hashlib.sha256).hexdigest()
        await self.call("pay", "POST", "/api/payments/webhook", content=raw,
                        headers={"X-Signature": f"t={now},v1={signature}", "Content-Type": "application/json"})

    async def move(self, order, token, status):
        response = await self.call("change status", "POST", f"/api/orders/{order}/status", token,
                                   json={"status": status})
        done = response is not None and response.status_code == 200
        if not done:
            self.counts[f"could not set {status}"] += 1
        return done

    async def watch(self, order, token):
        """Reads the live stream until the server ends it."""
        try:
            async with self.http.stream("GET", f"/api/orders/{order}/track", timeout=None,
                                        headers={"Authorization": "Bearer " + token}) as response:
                async for line in response.aiter_lines():
                    if line.startswith("event:"):
                        self.streams[line[6:].strip()] += 1
            self.streams["streams ended by the server"] += 1
        except httpx.HTTPError:
            self.streams["streams broken"] += 1

    # Riders

    async def ride(self, rider):
        """Sends a position every 5 seconds while driving between random points."""
        near = self.options.near
        spot = [near[0] + self.random.uniform(-0.02, 0.02), near[1] + self.random.uniform(-0.02, 0.02)]
        target = list(spot)
        await asyncio.sleep(self.random.uniform(0, 5))
        while True:
            step = 8 * 5 / METRES_PER_DEGREE  # 8 m/s for 5 seconds
            gap = [target[0] - spot[0], target[1] - spot[1]]
            length = (gap[0] ** 2 + gap[1] ** 2) ** 0.5
            if length <= step:
                spot = list(target)
                target = [near[0] + self.random.uniform(-0.02, 0.02), near[1] + self.random.uniform(-0.02, 0.02)]
            else:
                spot = [spot[0] + gap[0] / length * step, spot[1] + gap[1] / length * step]
            begin = time.monotonic()
            await self.call("ping", "POST", f"/api/riders/{rider['id']}/location", rider["token"],
                            json={"lat": spot[0], "lng": spot[1]})
            await asyncio.sleep(max(0, 5 - (time.monotonic() - begin)))

    async def answer_offers(self, rider, deliveries):
        """Looks for offers regularly. Accepts most, declines some, ignores some."""
        seen = set()
        await asyncio.sleep(self.random.uniform(0, self.options.poll))
        while True:
            response = await self.call("list offers", "GET", f"/api/riders/{rider['id']}/offers", rider["token"])
            offers = response.json()["offers"] if response is not None and response.status_code == 200 else []
            for offer in offers:
                if offer["offer_id"] in seen:
                    continue
                seen.add(offer["offer_id"])
                if offer["order_id"] in self.ready_at:
                    self.times["READY until a rider saw the offer"].append(
                        time.monotonic() - self.ready_at.pop(offer["order_id"]))
                choice = self.random.random()
                if choice < self.options.ignore:
                    self.counts["offers ignored"] += 1
                elif choice < self.options.ignore + self.options.decline:
                    self.counts["offers declined"] += 1
                    await self.reply(rider, offer, "decline")
                else:
                    await self.accept(rider, offer, deliveries)
            await asyncio.sleep(self.options.poll)

    def reply(self, rider, offer, verb):
        return self.call(verb, "POST", f"/api/riders/{rider['id']}/offers/{offer['offer_id']}/{verb}",
                         rider["token"])

    async def accept(self, rider, offer, deliveries):
        # Sent twice at once, like a phone that retries on a bad connection.
        answers = await asyncio.gather(self.reply(rider, offer, "accept"), self.reply(rider, offer, "accept"))
        if not any(answer is not None and answer.status_code == 200 for answer in answers):
            self.counts["accepts refused"] += 1
            return
        order = offer["order_id"]
        self.riders_of[order].add(rider["id"])
        if len(self.riders_of[order]) > 1:
            self.problems.append(f"order {order} was given to two riders")
        # Counted after the accept was confirmed and until the delivery is sent, so it never counts too much.
        self.carrying[rider["id"]] += 1
        if self.carrying[rider["id"]] > rider["capacity"]:
            self.problems.append(f"rider {rider['id']} carries more than {rider['capacity']}")
        deliveries.create_task(self.deliver(rider, order))

    async def deliver(self, rider, order):
        await asyncio.sleep(self.random.uniform(3, self.options.pickup))
        await self.move(order, rider["token"], "PICKED_UP")
        await asyncio.sleep(self.random.uniform(5, 15))
        self.carrying[rider["id"]] -= 1
        await self.move(order, rider["token"], "DELIVERED")

    # The run

    async def run(self):
        options = self.options
        response = await self.http.post("/api/eval/actors", timeout=120, json={
            "riders": options.riders, "restaurants": options.outlets, "customers": options.customers,
            "near": {"lat": options.near[0], "lng": options.near[1]}, "rider_capacity": options.capacity})
        response.raise_for_status()
        actors = response.json()
        async with asyncio.TaskGroup() as group:
            background = []
            for rider in actors["riders"]:
                background.append(group.create_task(self.ride(rider)))
                background.append(group.create_task(self.answer_offers(rider, group)))
            orders = [group.create_task(self.order(number, self.random.choice(actors["customers"]),
                                                   self.random.choice(actors["restaurants"])))
                      for number in range(options.orders)]
            placed = [result for result in await asyncio.gather(*orders) if result]
            states = await self.wait_until_finished(placed)
            for task in background:
                task.cancel()
            for _, _, watcher in placed:
                if watcher:
                    _, unfinished = await asyncio.wait([watcher], timeout=5)
                    if unfinished:
                        watcher.cancel()
                        self.problems.append("a stream stayed open after its order was finished")
        self.report(placed, states)

    async def wait_until_finished(self, placed):
        """Asks for every order until all are finished, or the time is up."""
        states = {}
        deadline = time.monotonic() + self.options.settle
        while True:
            for order, customer, _ in placed:
                if states.get(order, {}).get("status") in ("DELIVERED", "CANCELLED"):
                    continue
                response = await self.call("read order", "GET", f"/api/orders/{order}", customer["token"])
                if response is not None and response.status_code == 200:
                    states[order] = response.json()
            if all(states.get(order, {}).get("status") in ("DELIVERED", "CANCELLED") for order, _, _ in placed):
                return states
            if time.monotonic() > deadline:
                self.problems.append("some orders were not finished in time")
                return states
            await asyncio.sleep(2)

    def report(self, placed, states):
        for order, accepted in self.riders_of.items():
            if states.get(order, {}).get("rider_id") not in accepted:
                self.problems.append(f"order {order} names another rider than the one who accepted")
        if len(placed) != self.options.orders:
            self.problems.append(f"only {len(placed)} of {self.options.orders} orders were placed")
        for name, count in self.counts.items():
            if "HTTP 5" in name:
                self.problems.append(f"{name}, {count} times")

        requests = sum(len(values) for name, values in self.times.items() if not name.startswith("READY"))
        seconds = time.monotonic() - self.started
        print(f"Riders {self.options.riders}, orders {self.options.orders}, "
              f"placed over {self.options.duration} s, run time {seconds:.0f} s")
        print(f"Requests {requests}, {requests / seconds:.0f} per second")
        print("\nOrders at the end")
        for status, count in collections.Counter(state["status"] for state in states.values()).most_common():
            print(f"  {status}: {count}")
        print("\nTimes in milliseconds (p50, p99, max)")
        for name, values in sorted(self.times.items()):
            values.sort()
            p50, p99 = (values[min(len(values) - 1, int(len(values) * part))] for part in (0.5, 0.99))
            print(f"  {name}: {p50 * 1000:.0f}, {p99 * 1000:.0f}, {values[-1] * 1000:.0f} ({len(values)} times)")
        for title, counter in (("Other counts", self.counts), ("Live stream events", self.streams)):
            print(f"\n{title}")
            for name, count in sorted(counter.items()):
                print(f"  {name}: {count}")
        print(f"\nProblems: {len(self.problems)}")
        for problem in self.problems[:20]:
            print("  " + problem)


def read_options():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--url", default="http://localhost:8080")
    parser.add_argument("--riders", type=int, default=100)
    parser.add_argument("--orders", type=int, default=300)
    parser.add_argument("--outlets", type=int, default=10)
    parser.add_argument("--customers", type=int, default=50)
    parser.add_argument("--capacity", type=int, default=2)
    parser.add_argument("--duration", type=int, default=120, help="seconds over which orders are placed")
    parser.add_argument("--settle", type=int, default=240, help="seconds to wait for the last orders")
    parser.add_argument("--watchers", type=int, default=50, help="orders followed on the live stream")
    parser.add_argument("--ignore", type=float, default=0.1, help="share of offers a rider lets run out")
    parser.add_argument("--decline", type=float, default=0.1, help="share of offers a rider declines")
    parser.add_argument("--pickup", type=float, default=8, help="longest time in seconds until a rider collects")
    parser.add_argument("--poll", type=float, default=1, help="seconds between a rider's looks for offers")
    parser.add_argument("--near", type=float, nargs=2, default=(12.97, 77.59), metavar=("LAT", "LNG"))
    parser.add_argument("--seed", type=int, default=1)
    options = parser.parse_args()
    options.secret = os.environ.get("PAYMENT_WEBHOOK_SECRET")
    if not options.secret:
        parser.error("set PAYMENT_WEBHOOK_SECRET to the secret of the running backend")
    return options


async def main():
    options = read_options()
    limits = httpx.Limits(max_connections=1000, max_keepalive_connections=1000)
    async with httpx.AsyncClient(base_url=options.url, timeout=30, limits=limits) as http:
        city = City(options, http)
        await city.run()
    return 1 if city.problems else 0


if __name__ == "__main__":
    sys.exit(asyncio.run(main()))
