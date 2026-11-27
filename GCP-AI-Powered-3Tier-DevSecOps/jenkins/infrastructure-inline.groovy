/* Paste into Jenkins job: Definition = Pipeline script (NOT Pipeline script from SCM).
 * Requires Jenkins agent tools: git, terraform, python3, pip, checkov, trivy.
 * Jenkins runtime identity must have ADC. Configure credentials outside this script.
 */
pipeline {
  agent any
  options { timestamps(); disableConcurrentBuilds(); timeout(time: 90, unit: 'MINUTES') }
  parameters {
    booleanParam(name: 'PLAN_ONLY', defaultValue: true, description: 'Run checks and plan only; do not apply')
    booleanParam(name: 'RUN_APPLY', defaultValue: false, description: 'Request Terraform apply after human approval')
    booleanParam(name: 'STATE_BACKEND_VERIFIED', defaultValue: false, description: 'Set true ONLY after confirming this checkout connects to the existing non-empty Terraform state')
  }
  environment {
    INFRA_REPO_URL = "${env.INFRA_REPO_URL ?: 'https://github.com/prashantmukadam16/GCP-Infracode-DevSecOps.git'}"
    INFRA_BRANCH = "${env.INFRA_BRANCH ?: 'main'}"
    TF_ROOT = "${env.TF_ROOT ?: 'terraform'}"
    GCP_PROJECT_ID = "${env.GCP_PROJECT_ID ?: 'project-88c619e6-27a3-4887-94b'}"
    GCP_REGION = "${env.GCP_REGION ?: 'us-central1'}"
    GOOGLE_CLOUD_PROJECT = "${env.GCP_PROJECT_ID ?: 'project-88c619e6-27a3-4887-94b'}"
    GOOGLE_CLOUD_LOCATION = "${env.GCP_REGION ?: 'us-central1'}"
    GOOGLE_GENAI_USE_ENTERPRISE = 'true'
    TF_IN_AUTOMATION = 'true'
    TF_INPUT = 'false'
  }
  stages {
    stage('Checkout control repo') { steps { git branch: 'main', url: "${env.CONTROL_REPO_URL ?: 'https://github.com/prashantmukadam16/GCP-AI-Powered-3Tier-DevSecOps.git'}" } }
    stage('Checkout existing infrastructure repo') {
      steps {
        dir('infra-src') { git branch: env.INFRA_BRANCH, url: env.INFRA_REPO_URL }
        sh '''set -eu
          test -d "infra-src/${TF_ROOT}"
          echo "Terraform root: ${TF_ROOT}"
          git -C infra-src rev-parse --short HEAD
        '''
      }
    }
    stage('Verify existing Terraform workspace and backend') {
      steps {
        script { if (!params.STATE_BACKEND_VERIFIED) error('STOP: verify existing backend/state location and confirm this checkout reads the existing non-empty state before setting STATE_BACKEND_VERIFIED=true.') }
        dir('infra-src') {
          sh '''set -eu
            terraform -chdir="${TF_ROOT}" version
            # init uses the backend configuration already present in the existing repo.
            # Deliberately do NOT use -migrate-state or -reconfigure.
            terraform -chdir="${TF_ROOT}" init -input=false
            terraform -chdir="${TF_ROOT}" workspace show
            terraform -chdir="${TF_ROOT}" state list > ../terraform-state-addresses.txt
            test -s ../terraform-state-addresses.txt || { echo 'STOP: Terraform state is empty in this checkout. Do not plan/apply.'; exit 2; }
            echo "State address count: $(wc -l < ../terraform-state-addresses.txt)"
            # State content is never printed or uploaded to AI.
          '''
        }
      }
    }
    stage('Terraform and IaC validation') {
      steps {
        dir('infra-src') {
          sh '''set -eu
            terraform -chdir="${TF_ROOT}" fmt -check -recursive
            terraform -chdir="${TF_ROOT}" validate
            checkov -d "${TF_ROOT}" --framework terraform --quiet
            trivy config "${TF_ROOT}" --severity HIGH,CRITICAL --exit-code 1 --format table
          '''
        }
      }
    }
    stage('Terraform plan') {
      steps {
        dir('infra-src') {
          sh '''set -eu
            terraform -chdir="${TF_ROOT}" plan -input=false -out=../dev.tfplan
            terraform -chdir="${TF_ROOT}" show -json ../dev.tfplan > ../plan.json
            python3 ../scripts/terraform-change-summary.py ../plan.json > ../plan-summary.txt
            cat ../plan-summary.txt
          '''
        }
      }
    }
    stage('Vertex AI advisory review') {
      steps {
        sh '''set -eu
          python3 -m venv .venv-ai
          . .venv-ai/bin/activate
          pip install --quiet -r ai-engine/requirements.txt
          python ai-engine/analyze.py --input infra-src/plan-summary.txt --output ai-infra-review.md
          cat ai-infra-review.md
        '''
        archiveArtifacts artifacts: 'ai-infra-review.md,infra-src/plan-summary.txt', fingerprint: true
      }
    }
    stage('Human approval and apply') {
      when { expression { return params.RUN_APPLY && !params.PLAN_ONLY } }
      steps {
        input message: 'Review Terraform plan, AI advisory, and security scan results. Approve DEV apply?', ok: 'Approve DEV apply'
        dir('infra-src') {
          sh '''set -eu
            terraform -chdir="${TF_ROOT}" apply -input=false -auto-approve ../dev.tfplan
          '''
        }
      }
    }
  }
  post { always { echo 'Pipeline complete. No destroy action is included.' } }
}
