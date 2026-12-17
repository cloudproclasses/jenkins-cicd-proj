// Jenkins pipeline for catalog-service
//
//   Checkout ─► Build ─► Test ─► Docker Image ─► Security Scan ─► Publish ─► Deploy
//
// Every branch and pull request runs Checkout through Security Scan.
// Only main is published to the registry and deployed to the server.
//
// Jenkins agent needs: Docker (the Maven build runs inside a Maven container, so no JDK
// or Maven install is needed on the agent).
// Plugins: Pipeline, Git, Docker Pipeline, Credentials Binding, JUnit, Timestamper
// (all in the "suggested plugins" set, except Docker Pipeline).
// Credentials and placeholders: see README "Set up Jenkins".

pipeline {
    agent any

    options {
        skipDefaultCheckout(true)
        timestamps()
        timeout(time: 30, unit: 'MINUTES')
        disableConcurrentBuilds()
        buildDiscarder(logRotator(numToKeepStr: '20', artifactNumToKeepStr: '5'))
    }

    parameters {
        booleanParam(name: 'DEPLOY', defaultValue: true,
                description: 'Deploy to the server after a successful build of main')
    }

    environment {
        // ---- Placeholders: replace before the first deploy (see README) -------------
        IMAGE_NAME               = 'ghcr.io/cloudproclasses/jenkins-cicd-proj'
        REGISTRY                 = 'ghcr.io'               // registry host to log in to (docker.io for Docker Hub)
        REGISTRY_CREDS           = 'registry-credentials'  // Jenkins credential: Username with password
        DEPLOY_HOST              = 'CHANGE_ME_SERVER_IP'   // server IP or hostname
        DEPLOY_USER              = 'deploy'                // SSH user on the server
        DEPLOY_PORT              = '22'
        DEPLOY_PATH              = '/opt/catalog-service'
        DEPLOY_SSH_CREDS         = 'deploy-ssh-key'        // Jenkins credential: SSH Username with private key
        DEPLOY_KNOWN_HOSTS_CREDS = 'deploy-known-hosts'    // Jenkins credential: Secret text (ssh-keyscan output)
        APP_URL                  = ''                      // optional, e.g. http://203.0.113.10, checked after deploy
        // -------------------------------------------------------------------------------

        // Pinned by digest: a tag can be moved to point at a different image.
        TRIVY_IMAGE = 'aquasec/trivy:0.77.0@sha256:2549d88efbca87517ad102cbd43e741624b5ecd04cb86fa17798774f5a80844c'
        // Maven cache kept in the workspace, so builds after the first are fast.
        MVN_FLAGS   = '-B -ntp -Dmaven.repo.local=.m2/repository'
        MAVEN_OPTS  = '-Duser.home=/tmp'
    }

    stages {
        stage('Checkout') {
            steps {
                script {
                    def scmVars = checkout scm
                    env.GIT_FULL  = sh(script: 'git rev-parse HEAD', returnStdout: true).trim()
                    env.IMAGE_TAG = "sha-${env.GIT_FULL.take(7)}"
                    env.IMAGE     = "${env.IMAGE_NAME}:${env.IMAGE_TAG}"
                    def branch    = env.BRANCH_NAME ?: scmVars.GIT_BRANCH ?: ''
                    env.ON_MAIN   = (branch.replaceFirst(/^origin\//, '') == 'main') ? 'true' : 'false'
                    currentBuild.displayName = "#${env.BUILD_NUMBER} ${env.IMAGE_TAG}"
                }
                echo "Branch main: ${env.ON_MAIN}, image: ${env.IMAGE}"
            }
        }

        stage('Build') {
            agent {
                docker {
                    image 'maven:3.9-eclipse-temurin-25'
                    reuseNode true
                }
            }
            steps {
                sh 'mvn $MVN_FLAGS -DskipTests package'
                archiveArtifacts artifacts: 'target/app.jar', fingerprint: true
            }
        }

        stage('Test') {
            agent {
                docker {
                    image 'maven:3.9-eclipse-temurin-25'
                    reuseNode true
                }
            }
            steps {
                // Unit tests (*Test), integration tests (*IT) and the code-coverage minimum.
                sh 'mvn $MVN_FLAGS verify'
            }
            post {
                always {
                    junit testResults: 'target/surefire-reports/*.xml, target/failsafe-reports/*.xml',
                          allowEmptyResults: true
                    archiveArtifacts artifacts: 'target/site/jacoco/**', allowEmptyArchive: true
                }
            }
        }

        stage('Docker Image') {
            steps {
                sh '''
                    docker build --pull -t "$IMAGE" \
                      --build-arg APP_VERSION="$IMAGE_TAG" \
                      --build-arg APP_COMMIT="$GIT_FULL" .
                '''
                // Smoke test: the image starts, is ready, serves the API, is not root,
                // and shuts down cleanly. Same hardening flags as on the server.
                sh '''
                    name="smoke-$IMAGE_TAG-$BUILD_NUMBER-$$"
                    trap 'docker rm -f "$name" >/dev/null 2>&1 || true' EXIT
                    docker run -d --name "$name" --read-only --tmpfs /tmp --cap-drop ALL \
                      --security-opt no-new-privileges "$IMAGE"

                    ready=no
                    for i in $(seq 1 60); do
                      if docker exec "$name" wget -qO- http://127.0.0.1:8080/actuator/health/readiness 2>/dev/null | grep -q UP; then
                        ready=yes; break
                      fi
                      sleep 2
                    done
                    if [ "$ready" != yes ]; then docker logs "$name"; exit 1; fi

                    docker exec "$name" wget -qO- http://127.0.0.1:8080/actuator/info | grep -q "$IMAGE_TAG"
                    docker exec "$name" wget -qO- http://127.0.0.1:8080/api/v1/products | grep -q KB-100
                    test "$(docker exec "$name" id -u)" != "0"

                    docker stop -t 30 "$name"
                    code=$(docker inspect -f '{{.State.ExitCode}}' "$name")
                    # The JVM exits with 143 (128 + SIGTERM) after a graceful shutdown.
                    case "$code" in 0|143) ;; *) docker logs "$name"; echo "unclean exit: $code"; exit 1 ;; esac
                    docker logs "$name" | tail -n 5
                '''
            }
        }

        stage('Security Scan') {
            steps {
                sh '''
                    docker run --rm \
                      -v /var/run/docker.sock:/var/run/docker.sock \
                      -v trivy-cache:/root/.cache/ \
                      "$TRIVY_IMAGE" image --scanners vuln --severity HIGH,CRITICAL \
                      --ignore-unfixed --exit-code 1 --no-progress "$IMAGE"
                '''
            }
        }

        stage('Publish') {
            when { environment name: 'ON_MAIN', value: 'true' }
            steps {
                withCredentials([usernamePassword(credentialsId: env.REGISTRY_CREDS,
                        usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
                    sh '''
                        printf '%s\\n' "$REG_PASS" | docker login "$REGISTRY" -u "$REG_USER" --password-stdin
                        docker tag "$IMAGE" "$IMAGE_NAME:latest"
                        docker push "$IMAGE"
                        docker push "$IMAGE_NAME:latest"
                        docker logout "$REGISTRY"
                    '''
                }
            }
        }

        stage('Deploy') {
            when {
                allOf {
                    environment name: 'ON_MAIN', value: 'true'
                    expression { params.DEPLOY }
                    // Skipped until the server placeholder above is replaced.
                    expression { !env.DEPLOY_HOST.contains('CHANGE_ME') }
                }
            }
            steps {
                withCredentials([
                        sshUserPrivateKey(credentialsId: env.DEPLOY_SSH_CREDS, keyFileVariable: 'SSH_KEY'),
                        string(credentialsId: env.DEPLOY_KNOWN_HOSTS_CREDS, variable: 'KNOWN_HOSTS'),
                        usernamePassword(credentialsId: env.REGISTRY_CREDS,
                                usernameVariable: 'REG_USER', passwordVariable: 'REG_PASS')]) {
                    sh '''
                        set -eu
                        known_hosts=$(mktemp)
                        trap 'rm -f "$known_hosts"' EXIT
                        printf '%s\\n' "$KNOWN_HOSTS" > "$known_hosts"
                        opts="-o UserKnownHostsFile=$known_hosts -o StrictHostKeyChecking=yes -o BatchMode=yes -o ConnectTimeout=20"

                        remote() { ssh -i "$SSH_KEY" -p "$DEPLOY_PORT" $opts "$DEPLOY_USER@$DEPLOY_HOST" "$@"; }

                        remote "mkdir -p '$DEPLOY_PATH'"
                        scp -q -i "$SSH_KEY" -P "$DEPLOY_PORT" $opts \
                          deploy/compose.yaml deploy/deploy.sh "$DEPLOY_USER@$DEPLOY_HOST:$DEPLOY_PATH/"

                        # The registry password goes over stdin, never on a command line.
                        printf '%s\\n' "$REG_PASS" | remote "bash '$DEPLOY_PATH/deploy.sh' '$IMAGE' '$REG_USER'"
                    '''
                }
                script {
                    if (env.APP_URL?.trim()) {
                        sh 'curl -fsS --retry 10 --retry-delay 3 --retry-all-errors --max-time 10 "${APP_URL%/}/actuator/health/readiness"'
                    }
                }
            }
        }
    }

    post {
        success {
            echo "Done: ${env.IMAGE}"
        }
        always {
            // Free disk on the agent: remove this build's image tags (base layers stay cached).
            sh 'if [ -n "${IMAGE:-}" ]; then docker image rm "$IMAGE" "$IMAGE_NAME:latest" >/dev/null 2>&1 || true; fi'
        }
    }
}
