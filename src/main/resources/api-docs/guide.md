Takes a food order from payment to delivery: it offers each ready order to the nearest free rider and shows the customer the rider's position live.

The groups below follow one order from top to bottom. **There are two ways to try them.** Both take the same steps and differ only at the start and at the end.

- **Way A, test people:** one call creates a customer, a restaurant and a rider with ready tokens. No passwords and no delivery code. Start here.
- **Way B, real accounts:** you log in with email and password, and the rider needs the customer's 6-digit code to deliver.

## Before you start

- **Most endpoints need a token.** They show a lock: open while this tab has no token, closed after **Authorize**. Without a token they answer 401. Endpoints without a lock are free to use.
- **Open this page in three browser tabs:** customer, restaurant, rider. In each tab press **Authorize** and paste the token of that person. A token is valid for one hour.
- Two steps need a terminal (on Windows: Git Bash): paying, because a payment must be signed, and the live stream, because this page cannot show a stream while it runs.

## Way A: test people

1. **No token:** `POST /api/eval/actors` with the example "Way A". Copy the three tokens, the restaurant id and the rider id. Authorize each tab.
2. **Customer:** `POST /api/orders`. Put in the restaurant id. The answer is `PLACED` and has the order id and the total.
3. **Terminal:** pay with the command shown at `POST /api/payments/webhook`.
4. **Restaurant:** `POST /api/orders/{id}/status` with `ACCEPTED`.
5. **Rider:** `POST /api/riders/{id}/location`. A rider who was silent for 60 seconds gets no offers.
6. **Restaurant:** `POST /api/orders/{id}/status` with `READY`. Now a rider is searched.
7. **Rider, within 30 seconds:** `GET /api/riders/{id}/offers`, then `POST /api/riders/{id}/offers/{offerId}/accept`.
8. **Rider:** `POST /api/orders/{id}/status` with `PICKED_UP`, then with `DELIVERED`. Done.

This way exists only where the server runs with `EVAL_ENABLED=true`. Otherwise use way B.

## Way B: real accounts

1. **No token:** `POST /api/auth/login` three times, with the examples for customer, restaurant and rider. Authorize each tab. The restaurant id and the rider id are already in the examples.
2. Do steps 2 to 7 of way A. Only the demo restaurant's own riders get its orders.
3. **Customer, in the terminal, before pickup:** open the live stream with the command shown at `GET /api/orders/{id}/track`, and leave it open.
4. **Rider:** `POST /api/orders/{id}/status` with `PICKED_UP`. The stream now shows `handover_otp`, the 6-digit code.
5. **Rider:** `POST /api/orders/{id}/deliver` with that code. Done. `DELIVERED` at the status endpoint is refused with `OTP_REQUIRED` here.

With an account of your own: a new customer can order at once (`POST /api/auth/signup/customer`). A new rider (`POST /api/auth/signup/rider`) gets no offers until the restaurant approves them (`POST /api/outlets/{outletId}/riders/{riderId}/approval`).

## If something does not work

- **401** `UNAUTHENTICATED`: this tab has no token, or it is older than an hour.
- **403** `FORBIDDEN`: the token belongs to another role. Use the tab of the person named under "Who".
- **404** `ORDER_NOT_FOUND`: the order is not yours. A restaurant also gets this until the order is paid.
- **409**: the order is not that far yet, or already further. `code` in the answer says which.
- **No offers:** the 30 seconds are over, or the rider was silent. A rider is asked only once for each order, so place a new order and send the position just before `READY`.

Every refusal has the same form: `status`, `detail` for people and `code` for programs.
