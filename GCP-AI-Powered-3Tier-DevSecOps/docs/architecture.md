# Architecture notes

- **Three application tiers:** frontend/presentation, backend/API, and data tier (Cloud SQL private IP). The manifests in this starter are examples and must be adapted to the actual application images, ports, health endpoints, and DB driver.
- **CI:** Jenkins inline Pipeline Script checks out the existing app or infra repo into a dedicated subdirectory.
- **Security:** Gitleaks, Trivy, Checkov, and SonarQube are integrated as stages; install and configure the tools on the Jenkins agent first.
- **AI:** Vertex AI receives only minimal sanitized summaries and produces advisory Markdown. The AI service account should not have resource mutation permissions.
- **CD:** Jenkins publishes an immutable image tag. A reviewed GitOps change updates manifests. Argo CD owns deployment reconciliation.
- **Identity:** Jenkins uses ADC or service-account impersonation; GKE workloads use Workload Identity Federation for GKE. Avoid long-lived JSON keys.
