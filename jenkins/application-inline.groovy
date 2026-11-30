/* Paste into Jenkins job: Definition = Pipeline script (NOT Pipeline script from SCM).
 * Set APP_BUILD_CONTEXT and APP_DOCKERFILE after inspecting the existing app repo.
 */
pipeline {
  agent any
  options { timestamps(); disableConcurrentBuilds(); timeout(time: 90, unit: 'MINUTES') }
  environment {
    APP_REPO_URL = "${env.APP_REPO_URL ?: 'https://github.com/prashantmukadam16/3-Tier-Application-Architecture-DevSecOps.git'}"
    APP_BRANCH = "${env.APP_BRANCH ?: 'main'}"
    APP_BUILD_CONTEXT = "${env.APP_BUILD_CONTEXT ?: '.'}"
    APP_DOCKERFILE = "${env.APP_DOCKERFILE ?: 'Dockerfile'}"
    APP_IMAGE_NAME = "${env.APP_IMAGE_NAME ?: 'three-tier-app'}"
    GCP_PROJECT_ID = "${env.GCP_PROJECT_ID ?: 'project-88c619e6-27a3-4887-94b'}"
    GCP_REGION = "${env.GCP_REGION ?: 'us-central1'}"
    AR_REPOSITORY = "${env.AR_REPOSITORY ?: 'dev-apps'}"
    GOOGLE_CLOUD_PROJECT = "${env.GCP_PROJECT_ID ?: 'project-88c619e6-27a3-4887-94b'}"
    GOOGLE_CLOUD_LOCATION = "${env.GCP_REGION ?: 'us-central1'}"
    GOOGLE_GENAI_USE_ENTERPRISE = 'true'
  }
  stages {
    stage('Checkout control repo') { steps { git branch: 'main', url: "${env.CONTROL_REPO_URL ?: 'https://github.com/prashantmukadam16/GCP-AI-Powered-3Tier-DevSecOps.git'}" } }
    stage('Checkout application repo') {
      steps {
        dir('app-src') { git branch: env.APP_BRANCH, url: env.APP_REPO_URL }
        sh '''set -eu
          test -d "app-src/${APP_BUILD_CONTEXT}"
          test -f "app-src/${APP_DOCKERFILE}"
          git -C app-src rev-parse --short HEAD > app-commit.txt
        '''
      }
    }
    stage('Secret and source scanning') {
      steps {
        sh '''set -eu
          gitleaks detect --source app-src --no-git --redact --exit-code 1
          trivy fs app-src --scanners vuln,misconfig,secret --severity HIGH,CRITICAL --exit-code 1
        '''
      }
    }
    stage('Tests and SonarQube') {
      steps {
        sh '''set -eu
          if [ -n "${APP_TEST_COMMAND:-}" ]; then
            cd "app-src" && sh -lc "$APP_TEST_COMMAND"
          else
            echo 'APP_TEST_COMMAND is not configured; application-specific unit tests must be added before production use.'
          fi
        '''
        withCredentials([string(credentialsId: 'sonar-token', variable: 'SONAR_TOKEN')]) {
          withSonarQubeEnv('sonar') {
            dir('app-src') {
              sh '''set -eu
                : "${SONAR_PROJECT_KEY:?Set SONAR_PROJECT_KEY}"
                sonar-scanner -Dsonar.projectKey="${SONAR_PROJECT_KEY}" -Dsonar.sources=. -Dsonar.host.url="${SONAR_HOST_URL}" -Dsonar.token="${SONAR_TOKEN}"
              '''
            }
          }
        }
        timeout(time: 10, unit: 'MINUTES') { waitForQualityGate abortPipeline: true }
      }
    }
    stage('AI advisory review') {
      steps {
        sh '''set -eu
          printf 'Application commit: %s\\nBuild context: %s\\nDockerfile path: %s\\nScanners: Gitleaks and Trivy configured. Review is advisory only; inspect scanner reports in Jenkins.' "$(cat app-commit.txt)" "${APP_BUILD_CONTEXT}" "${APP_DOCKERFILE}" > ai-app-input.txt
          python3 -m venv .venv-ai
          . .venv-ai/bin/activate
          pip install --quiet -r ai-engine/requirements.txt
          python ai-engine/analyze.py --input ai-app-input.txt --output ai-app-review.md
          cat ai-app-review.md
        '''
        archiveArtifacts artifacts: 'ai-app-review.md,app-commit.txt', fingerprint: true
      }
    }
    stage('Build and scan container') {
      steps {
        script {
          env.IMAGE_TAG = sh(script: 'git -C app-src rev-parse --short=12 HEAD', returnStdout: true).trim()
          env.IMAGE_URI = "${GCP_REGION}-docker.pkg.dev/${GCP_PROJECT_ID}/${AR_REPOSITORY}/${APP_IMAGE_NAME}:${IMAGE_TAG}"
        }
        sh '''set -eu
          gcloud auth configure-docker "${GCP_REGION}-docker.pkg.dev" --quiet
          docker build -f "app-src/${APP_DOCKERFILE}" -t "${IMAGE_URI}" "app-src/${APP_BUILD_CONTEXT}"
          trivy image --severity HIGH,CRITICAL --exit-code 1 "${IMAGE_URI}"
          docker push "${IMAGE_URI}"
          echo "Published image: ${IMAGE_URI}"
        '''
      }
    }
  }
  post { always { echo 'Application pipeline complete. This pipeline does not kubectl apply or change GitOps manifests.' } }
}
