# db/

Postgres connection, sessions and queries.

- `session.py`: engine and the per-request session (`get_db`).
- `queries.py`: every query the routes and services use. The frame list joins each frame to its
  current front sprite in one query.
