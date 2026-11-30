# GCP AI-Powered 3-Tier DevSecOps

A starter control-plane repository for AI-assisted (advisory-only) infrastructure and application CI/CD on Google Cloud.

## Design goals
- Keep the existing Terraform infrastructure repository and its state separate and unchanged until a state/backend review is completed.
- Keep Jenkins jobs configured as **Pipeline script** (inline), not **Pipeline script from SCM**. Copy the relevant script from `jenkins/` into the Jenkins job. The script then checks out the required source repositories.
- Use Vertex AI through the Google Gen AI SDK. AI output is advisory only; a human remains responsible for Terraform approval and deployment policy.
- Publish immutable container tags to Artifact Registry and use Argo CD to reconcile Kubernetes manifests.
- Use ADC / workload identity rather than long-lived service-account JSON keys.

## Repositories
1. Existing app: `https://github.com/prashantmukadam16/3-Tier-Application-Architecture-DevSecOps.git`
2. Existing infrastructure: `https://github.com/prashantmukadam16/GCP-Infracode-DevSecOps.git`
3. This control repository: `GCP-AI-Powered-3Tier-DevSecOps`

The app build context and Dockerfile path are configurable in Jenkins because the app repository layout must be confirmed before integration.

## Architecture

```mermaid
flowchart TB
  APP[Existing 3-tier application Git repo] --> AJ[Jenkins Application Pipeline - inline]
  INFRA[Existing Terraform Git repo] --> IJ[Jenkins Infrastructure Pipeline - inline]
  AJ --> TEST[Tests + SonarQube + Gitleaks + Trivy]
  IJ --> CHECK[fmt + validate + Checkov + Trivy]
  TEST --> AIREV1[Vertex AI advisory review]
  CHECK --> PLAN[Terraform plan]
  PLAN --> AIREV2[Vertex AI advisory review]
  AIREV1 --> BUILD[Docker build + image scan]
  BUILD --> AR[Artifact Registry - immutable SHA tag]
  AIREV2 --> APPROVE[Human approval]
  APPROVE --> APPLY[Terraform apply]
  APPLY --> GKE[GKE DEV + VPC + private Cloud SQL]
  AR --> GIT[GitOps manifest update / reviewed PR]
  GIT --> CD[Argo CD]
  CD --> GKE
  GKE --> FE[Frontend]
  GKE --> BE[Backend/API]
  BE --> DB[(Cloud SQL - private IP)]
```

## Repository structure

```text
.
├── README.md
├── .gitignore
├── ai-engine/
│   ├── analyze.py
│   └── requirements.txt
├── config/
│   └── ai-policy.md
├── docs/
│   ├── architecture.md
│   ├── deployment-guide.md
│   └── security-boundaries.md
├── jenkins/
│   ├── infrastructure-inline.groovy
│   └── application-inline.groovy
├── kubernetes/
│   ├── namespace.yaml
│   ├── frontend-deployment.yaml
│   ├── frontend-service.yaml
│   ├── backend-deployment.yaml
│   └── backend-service.yaml
├── gitops/
│   └── application-dev.yaml
└── scripts/
    └── terraform-change-summary.py
```

## Prerequisites
- GCP project with billing enabled; this starter defaults to `project-88c619e6-27a3-4887-94b`, region `us-central1`, environment `dev`.
- Existing GKE cluster, Artifact Registry repository, and Terraform root must be verified before pipeline execution.
- Jenkins agents need `git`, `gcloud`, `terraform`, `python3`, `pip`, `docker`, `kubectl`, `trivy`, `checkov`, `gitleaks`, and SonarScanner as applicable.
- Jenkins runtime identity should use Application Default Credentials (ADC) and least-privilege IAM. Do not create/download service-account keys for this project unless there is no viable federation/ADC option.
- Configure Jenkins credentials for GitHub read access and SonarQube token. Do not put secrets in this repository.

## Vertex AI setup
The AI helper uses the current `google-genai` SDK interface. Set the following in the Jenkins job/agent environment:

```bash
export GOOGLE_GENAI_USE_ENTERPRISE=true
export GOOGLE_CLOUD_PROJECT=project-88c619e6-27a3-4887-94b
export GOOGLE_CLOUD_LOCATION=us-central1
export AI_MODEL_ID='SET_A_MODEL_AVAILABLE_IN_YOUR_REGION'
```

Grant the Jenkins runtime identity only the required Vertex AI invocation permission (commonly `roles/aiplatform.user`, after IAM review). The SDK client is initialized with `genai.Client(http_options=HttpOptions(api_version='v1'))`; the environment selects the Vertex AI backend. Confirm model availability and quota in the chosen region. Install the SDK in an isolated Python environment:

```bash
python3 -m venv .venv
. .venv/bin/activate
pip install -r ai-engine/requirements.txt
```

Test:

```bash
printf 'Review this sanitized DEV pipeline summary. Return risks and recommendations only.' > /tmp/ai-input.txt
python ai-engine/analyze.py --input /tmp/ai-input.txt --output /tmp/ai-review.md
cat /tmp/ai-review.md
```

## Important Terraform state protection
The infrastructure pipeline clones the existing infrastructure repository into a separate `infra-src` directory. It does not copy state into this repository, change backend configuration, run `terraform init -migrate-state`, delete the Jenkins workspace, or destroy infrastructure. Before the first run, inspect the existing backend, workspace, state location, and state list. Back up state using your approved secure process. Never commit or upload state files.

## Jenkins job configuration
Create two Jenkins Pipeline jobs and choose **Pipeline script** under Definition. Paste the contents of the matching `jenkins/*-inline.groovy` file into the Script box. Do not choose Pipeline script from SCM.

### Infrastructure job parameters / environment
Set these environment variables in the job or Jenkins global configuration. Set the `STATE_BACKEND_VERIFIED` build parameter only after confirming this checkout connects to the existing non-empty state. If the current project uses a local state file in the old Jenkins workspace, STOP: this separate checkout will not automatically see it; do not set the parameter and do not run plan/apply until a safe state strategy is approved.
- `INFRA_REPO_URL` (defaults to existing infra repository)
- `INFRA_BRANCH` (defaults to `main`)
- `TF_ROOT` (defaults to `terraform`; change only after verifying the actual root)
- `GCP_PROJECT_ID`, `GCP_REGION`, `TF_VAR_environment=dev`
- `AI_MODEL_ID` to a model available to your project/region

### Application job parameters / environment
- `APP_REPO_URL` (defaults to existing app repository)
- `APP_BRANCH=main`
- `APP_BUILD_CONTEXT` (path relative to app repo; verify)
- `APP_DOCKERFILE` (path relative to app repo; verify)
- `APP_IMAGE_NAME` (for example `three-tier-app`)
- `AR_REPOSITORY` (existing Artifact Registry repository)
- `GKE_CLUSTER`, `GKE_LOCATION`, `K8S_NAMESPACE=dev`
- `SONAR_HOST_URL`, `SONAR_PROJECT_KEY`, Jenkins credentials ID `sonar-token`

The app pipeline intentionally stops before modifying the GitOps repository. After image publication and review, update the image tag in your GitOps branch through a reviewed commit/PR. Argo CD performs deployment. This prevents Jenkins and Argo CD from competing over cluster state.

## First-run checklist
1. Create this new GitHub repository as an empty repository.
2. Push this starter repository.
3. Verify the existing infra repo's Terraform root, backend, workspace and state. Do not run apply until the plan is reviewed.
4. Confirm existing GKE cluster and Artifact Registry repository names.
5. Configure ADC / service-account impersonation for Jenkins and least-privilege IAM.
6. Enable Vertex AI API and verify model/region availability.
7. Test AI helper with harmless synthetic text.
8. Configure the infrastructure Jenkins job and run `PLAN_ONLY=true` first.
9. Review plan and AI advisory output; only then run with the manual approval gate.
10. Configure app repo path/Dockerfile and validate the build locally or in a non-deploying Jenkins run.
11. Push a SHA-tagged image; update GitOps manifest through a reviewed change.
12. Configure Argo CD application and verify DEV rollout, health checks and rollback.

## What this starter does not assume
- It does not assume your application is Python, Node.js, Java, or any particular framework.
- It does not assume your Dockerfile path, container ports, Terraform backend, cluster name, Artifact Registry name, or Cloud SQL instance name.
- It does not provision or modify existing resources merely by being pushed to GitHub.

## Publication status
This archive is a starter repository bundle only. It has not been pushed to GitHub and does not create a GitHub repository. Create the empty repository under your account, then push these files using the commands in the deployment guide.
