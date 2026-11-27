# Security boundaries

1. Keep the existing Terraform state and backend in the existing infrastructure repository/backend. This repo contains no state.
2. Never use `terraform init -migrate-state`, `-reconfigure`, `terraform destroy`, workspace deletion, or Jenkins workspace cleanup as part of initial integration.
3. Review plan output and security findings manually. The AI review is not an approval gate.
4. Never send raw Terraform plan JSON, state, tfvars, credentials, source archives, secrets, or production data to Vertex AI.
5. Keep Terraform apply behind Jenkins `input` approval and least-privilege IAM.
6. Use Artifact Registry scoped permissions and immutable commit-SHA tags.
7. Let Argo CD reconcile Kubernetes; do not add `kubectl apply` to the image build pipeline.
8. Keep Cloud SQL private and inject connection material from Secret Manager/Kubernetes secret integration; do not commit secret manifests with real values.
