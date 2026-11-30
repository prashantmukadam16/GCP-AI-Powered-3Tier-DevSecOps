# AI review boundary
- Advisory only: never grant AI an IAM role that can mutate cloud resources.
- AI cannot approve, apply, destroy, deploy, merge, or execute shell commands.
- Human approval is mandatory for Terraform apply and GitOps changes.
- Do not send Terraform state, tfvars, credentials, private keys, secrets, raw plan JSON, source archives, customer data, or production logs to the model.
- Send only minimal allowlisted summaries: resource addresses/types/actions, scanner finding identifiers/severity, sanitized build metadata.
- Treat model output as untrusted text. It is not a security gate or proof of compliance.
