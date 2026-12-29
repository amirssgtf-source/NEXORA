# NEXORA — Cloudflare host management

## Current safety mode

**Read-only preparation. No deployment is authorized.**

The GitHub Actions workflow `.github/workflows/cloudflare-workers-inventory.yml` is a manual inventory check. It uses Cloudflare API GET requests to list Workers and Pages projects. It does not create, update, delete, or deploy Cloudflare resources.

## Management approach

GitHub Actions is the control point. Cloudflare remains the hosting provider.

1. **Inventory (current):** list Workers and Pages projects and report the result in the Actions run summary.
2. **Diagnostics (next):** inspect project configuration, latest deployment status, and available domains using read-only API calls.
3. **Protected operations (later, only after explicit approval):** add separate workflows for deploy, rollback, or configuration changes. These must require manual dispatch and an explicit environment approval.
4. **Application release:** keep Android builds separate from web hosting operations.

## Security rules

- Keep `CLOUDFLARE_API_TOKEN` in GitHub Actions Secrets and `CLOUDFLARE_ACCOUNT_ID` in Actions Variables.
- Never print or upload the API token.
- Use read permissions for inventory and diagnostics only.
- Do not grant Pages Edit, Workers Edit, DNS Edit, or other write permissions until a specific approved operation requires them.
- Do not put credentials in workflow files, commits, logs, or artifacts.
- Do not run deployment, DNS, domain, database, or storage mutations in read-only workflows.
- Do not treat a successful inventory check as proof that a production site is deployed or healthy.

## Current known state

- GitHub repository: `amirssgtf-source/NEXORA`
- Cloudflare account ID is configured as a GitHub Actions variable.
- The Cloudflare token is configured as a GitHub Actions secret.
- Workers and Pages inventory workflow is enabled and manually triggered.
- The account inventory previously reported zero Workers; the Pages inventory must be confirmed from a successful run after the Pages Read permission change.

## Approval boundary

No deployment or Cloudflare configuration change may be performed unless the owner explicitly requests that exact action. A request to prepare hosting management is not deployment approval.
