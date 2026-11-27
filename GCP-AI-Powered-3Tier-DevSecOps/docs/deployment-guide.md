# Deployment guide (DEV)

## Phase 0 - inventory only
Run read-only checks against existing systems. Confirm project, region, cluster, registry, Terraform root, backend, workspace, state location, app build context, Dockerfile, exposed ports, and health endpoints. Do not run apply/destroy. If state is local to the old Jenkins workspace, a new checkout/job workspace will not automatically inherit it. Keep `STATE_BACKEND_VERIFIED=false` and do not run the infrastructure pipeline until a state-safe execution design is confirmed.

## Phase 1 - create repository
Create an empty GitHub repository named `GCP-AI-Powered-3Tier-DevSecOps`, clone it locally, copy this starter content, and push to `main`.

## Phase 2 - GCP APIs and identity
Enable Vertex AI API only after approval. Configure Jenkins ADC / impersonation. Grant least privilege for Vertex AI invocation, Artifact Registry writer, and only the Terraform permissions required by the existing pipeline. Do not give the AI runtime infrastructure write permissions. Verify GKE Workload Identity Federation and workload-specific service accounts.

## Phase 3 - infrastructure pipeline
Create Jenkins job `GCP-AI-Infrastructure-DEV`. Set Definition to Pipeline script and paste `jenkins/infrastructure-inline.groovy`. Set environment values. Start with `PLAN_ONLY=true`, `RUN_APPLY=false`. Inspect Terraform plan, Checkov/Trivy output, and AI advisory. Apply only after human review and approval.

## Phase 4 - application pipeline
Inspect the app repo and set `APP_BUILD_CONTEXT`, `APP_DOCKERFILE`, `APP_IMAGE_NAME`, and the correct registry. Add actual app test and SonarScanner commands. Configure Jenkins job `GCP-AI-Application-DEV` as Pipeline script and paste `jenkins/application-inline.groovy`. Run scans and build; verify SHA tag and registry push.

## Phase 5 - GitOps and Argo CD
Create/choose a separate GitOps repository or approved GitOps branch. Replace placeholders in manifests with actual image URIs, ports, probes, namespace, and DB integration. Commit/PR the image tag update. Apply Argo CD Application once through an approved bootstrap process. Verify Argo CD sync, rollout, health, service routing, DB private connectivity, and rollback procedure.

## Phase 6 - operational validation
Check logs, readiness/liveness, resource requests/limits, autoscaling, network policies, Cloud SQL connectivity, Secret Manager integration, vulnerability reports, and audit logs. Document rollback and cost controls before promoting beyond DEV.

## Publish the starter bundle
After extracting the ZIP, run from the extracted `GCP-AI-Powered-3Tier-DevSecOps` directory:

```bash
git init -b main
git add .
git commit -m "Initial commit - GCP AI Powered 3 Tier DevSecOps"
git remote add origin https://github.com/prashantmukadam16/GCP-AI-Powered-3Tier-DevSecOps.git
git push -u origin main
```

Create the empty GitHub repository first. This starter does not contain your existing application source or Terraform modules.
