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
7. Vite proxies `/api` to `http://localhost:8080`; if the backend port changes, update `frontend/vite.config.ts` consistently.

The backend script loads root `.env.local` into its own process only; it does not persist variables to Windows User/Machine settings and does not print values. The frontend script uses Vite's native `frontend/.env.local` loading. Copy `frontend/.env.local.example` to `frontend/.env.local` only if the API base URL needs overriding.

`application-local.yml` deliberately does not contain credentials or change the database target. It makes local-profile activation explicit while retaining the existing environment-variable contract. The local storage adapter remains disabled by default. Enable it only after setting `FILE_STORAGE_ENABLED=true`, a private `FILE_STORAGE_ROOT`, `FILE_MAX_PIXELS`, and `FILE_UNBOUND_TTL`, and securing Windows ACLs so only the backend account can access the directory.

## B4 WORKER test data

The SQL package under `sql/test-data/` contains:
- `m1_b4_mysql_precheck.sql`: read-only inspection.
- `m1_b4_mysql_seed_dictionary.sql`: inserts only clearly marked dictionary fixtures into `dhu_fix_m1_concurrency_test`.
- `m1_b4_mysql_verify.sql`: read-only verification.

The seed uses `USE dhu_fix_m1_concurrency_test` explicitly and only adds rows whose marker names do not already exist. It does not truncate/delete rows, create accounts, grant roles, create worker profiles, or write skill/area associations.

WORKER accounts must still be created through the existing administrator API `POST /api/admin/workers/accounts`; profiles through `POST /api/admin/workers`; skills and areas through their existing management APIs. This preserves server-side BCrypt, role assignment, authorization, and validation. It intentionally does not create another `dhu_admin`.

Run precheck first and inspect the selected database and all table statuses. Run the seed only when the target database is the dedicated test schema and all required tables exist. Never run this seed against `dhu_fix` or a shared team database. The seed is additive and repeatable by marker name, but it is not a full database migration.
