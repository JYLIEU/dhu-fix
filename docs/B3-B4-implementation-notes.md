# DHU-FIX B3 / B4 implementation notes

## B3 local startup

1. Copy repository-root `.env.local.example` to `.env.local`.
2. Fill `DB_USERNAME`, `DB_PASSWORD`, and a randomly generated `JWT_SECRET` (at least 32 characters). Do not commit `.env.local`.
3. Ensure the target MySQL database/schema and migrations have already been prepared by the project team. The backend script does not create or migrate databases.
4. In PowerShell, from the repository root:
   - `powershell -ExecutionPolicy Bypass -File .\scripts\start-backend.ps1`
   - In a second terminal: `powershell -ExecutionPolicy Bypass -File .\scripts\start-frontend.ps1`
5. If Maven is not on PATH, set `MVN_CMD` in the current PowerShell process or `.env.local` to the actual `mvn.cmd` path. If JDK 17 is not on PATH, set `JAVA_HOME`.
6. Frontend dependencies are not installed by the script. Run `npm ci` once in `frontend` when needed.
7. The M1 launcher selects `frontend/vite.m1-local.config.ts`, which inherits the shared Vite settings and forwards `/api` to `http://127.0.0.1:8081` by default. Use SERVER_PORT for the backend and DHU_FIX_PROXY_TARGET in the frontend process to override the defaults. From `frontend`, the equivalent command is `npm run dev -- --config vite.m1-local.config.ts --host 127.0.0.1 --port 5173`. Plain `npm run dev` uses the shared proxy on port 8081.

The backend script loads root `.env.local` into its own process only; it does not persist variables to Windows User/Machine settings and does not print values. The frontend script uses Vite's native `frontend/.env.local` loading. Copy `frontend/.env.local.example` to `frontend/.env.local` only if the API base URL needs overriding.

`application-local.yml` deliberately does not contain credentials or change the database target. It makes local-profile activation explicit while retaining the existing environment-variable contract. The local storage adapter remains disabled by default. Enable it only after setting `FILE_STORAGE_ENABLED=true`, a private `FILE_STORAGE_ROOT`, `FILE_MAX_PIXELS`, and `FILE_UNBOUND_TTL`, and securing Windows ACLs so only the backend account can access the directory.

## B4 WORKER test data

M1 provides the primary `WorkerDirectoryPort` through `DispatchWorkerDirectoryAdapter`. It reads the account and WORKER role, category proficiency from `worker_skill`, and campus, building or room coverage from `worker_area`. The target must be an enabled level-3 location under an enabled building and campus. Reservation and release join the caller's transaction. M2's quality port supplies the quality score when available.

Migration 01e adds compatibility columns, but those columns alone do not qualify a worker. The seed in 02 does not populate the required accounts, roles, skills and coverage. Reuse existing validated profiles. Do not duplicate skill or coverage data into the compatibility columns.

Check the M2 order lock separately before dispatch acceptance. With no explicit setting, the lock service requires a client while client creation requires explicit enablement. A missing client returns 503 for locked operations. The M1 launcher does not override this policy.

The SQL package under `sql/test-data/` contains:
- `m1_b4_mysql_precheck.sql`: read-only inspection.
- `m1_b4_mysql_seed_dictionary.sql`: inserts only clearly marked dictionary fixtures into `dhu_fix_m1_concurrency_test`.
- `m1_b4_mysql_verify.sql`: read-only verification.

The seed uses `USE dhu_fix_m1_concurrency_test` explicitly and only adds rows whose marker names do not already exist. It does not truncate/delete rows, create accounts, grant roles, create worker profiles, or write skill/area associations.

WORKER accounts must still be created through the existing administrator API `POST /api/admin/workers/accounts`; profiles through `POST /api/admin/workers`; skills and areas through their existing management APIs. This preserves server-side BCrypt, role assignment, authorization, and validation. It intentionally does not create another `dhu_admin`.

For an existing WORKER fixture, reuse the account and profile. Use only the read-only precheck and verification scripts against the intended test schema. The historical seed changes the selected database with `USE`. Keep it out of routine setup and preserve the concurrency-test database.
