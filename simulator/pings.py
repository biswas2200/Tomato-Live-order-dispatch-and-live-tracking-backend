"""Measures how many rider positions a running backend takes in. Needs EVAL_ENABLED=true.

Uses several processes and plain sockets, so that the backend is the limit and
not this script. Every rider sends one position every 5 seconds.
"""

import argparse
import asyncio
import http.client
import json
import multiprocessing
import random
import time

INTERVAL = 5


async def connection(host, port, riders, near, stop_at, times, failures):
    """Sends the positions of a few riders over one connection, evenly spread."""
    reader, writer = await asyncio.open_connection(host, port)
    pause = INTERVAL / len(riders)
    due = time.monotonic() + random.uniform(0, pause)
    turn = 0
    while time.monotonic() < stop_at:
        await asyncio.sleep(max(0, due - time.monotonic()))
        rider = riders[turn % len(riders)]
        body = json.dumps({"lat": near[0] + random.uniform(-0.03, 0.03), "lng": near[1] + random.uniform(-0.03, 0.03)})
        writer.write((f"POST /api/riders/{rider['id']}/location HTTP/1.1\r\nHost: {host}\r\n"
                      f"Authorization: Bearer {rider['token']}\r\nContent-Type: application/json\r\n"
                      f"Content-Length: {len(body)}\r\n\r\n{body}").encode())
        head = (await reader.readuntil(b"\r\n\r\n")).lower()
        for line in head.split(b"\r\n"):
            if line.startswith(b"content-length:"):
                await reader.readexactly(int(line.split(b":")[1]))
        if b"connection: close" in head:
            # The server ends a connection after a number of requests and says so.
            writer.close()
            reader, writer = await asyncio.open_connection(host, port)
        if b" 202 " not in head.split(b"\r\n", 1)[0]:
            failures.append(head.split(b"\r\n", 1)[0].decode())
        # From when it was due, so a slow answer also counts against the pings behind it.
        times.append(time.monotonic() - due)
        due += pause
        turn += 1
    writer.close()


def worker(options, riders, results):
    async def run():
        times, failures = [], []
        stop_at = time.monotonic() + options.duration
        groups = [riders[i::options.connections] for i in range(options.connections)]
        await asyncio.gather(*(connection(options.host, options.port, group, options.near, stop_at, times, failures)
                               for group in groups if group))
        results.put((times, failures))
    asyncio.run(run())


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--host", default="localhost")
    parser.add_argument("--port", type=int, default=8080)
    parser.add_argument("--riders", type=int, default=10_000)
    parser.add_argument("--duration", type=int, default=60)
    parser.add_argument("--processes", type=int, default=4)
    parser.add_argument("--connections", type=int, default=50, help="connections per process")
    parser.add_argument("--near", type=float, nargs=2, default=(12.97, 77.59), metavar=("LAT", "LNG"))
    options = parser.parse_args()

    api = http.client.HTTPConnection(options.host, options.port, timeout=120)
    api.request("POST", "/api/eval/actors", json.dumps({"riders": options.riders, "near": {
        "lat": options.near[0], "lng": options.near[1]}}), {"Content-Type": "application/json"})
    riders = json.loads(api.getresponse().read())["riders"]

    results = multiprocessing.Queue()
    processes = [multiprocessing.Process(target=worker, args=(options, riders[i::options.processes], results))
                 for i in range(options.processes)]
    for process in processes:
        process.start()
    collected = [results.get() for _ in processes]
    times = sorted(value for part, _ in collected for value in part)
    failures = [failure for _, part in collected for failure in part]
    print(f"Riders {options.riders}, one position every {INTERVAL} s, {options.duration} s")
    print(f"Accepted {len(times) - len(failures)}, {(len(times) - len(failures)) / options.duration:.0f} per second, "
          f"wanted {options.riders / INTERVAL:.0f}")
    print(f"Not accepted: {len(failures)} {sorted(set(failures))}")
    p50, p99 = (times[int(len(times) * part)] * 1000 for part in (0.5, 0.99))
    print(f"Milliseconds: p50 {p50:.1f}, p99 {p99:.1f}, max {times[-1] * 1000:.0f}")


if __name__ == "__main__":
    main()
