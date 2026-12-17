# jenkins-cicd-proj: catalog-service

A production-style **Java / Spring Boot** web application (a small product catalog with a web page and a REST API), built, tested and deployed by a **Jenkins** pipeline.

```
git push ─► Jenkins: Checkout ─► Build ─► Test ─► Docker Image ─► Security Scan ─► Publish ─► Deploy
                                  jar     unit +    build +         Trivy             push to    SSH to server,
                                          integr.   smoke test      HIGH/CRITICAL     registry   health check,
                                          tests,                                                 auto rollback
                                          coverage
```

## The application

| Path                              | What it is                                                      |
| --------------------------------- | --------------------------------------------------------------- |
| `/`                               | Web page: product list, add/delete, and the live version        |
| `GET /api/v1/products`            | List products                                                   |
| `GET /api/v1/products/{id}`       | One product (404 if missing)                                    |
| `POST /api/v1/products`           | Create (201 + `Location`; 400 on invalid input; 409 on duplicate SKU) |
| `PUT /api/v1/products/{id}`       | Update                                                          |
| `DELETE /api/v1/products/{id}`    | Delete (204)                                                    |
| `/actuator/health/liveness`       | Liveness probe: the process is up                               |
| `/actuator/health/readiness`      | Readiness probe: ready for traffic (goes down during shutdown)  |
| `/actuator/info`                  | Running version and commit, build time, Java version            |
| `/actuator/prometheus`            | Metrics for Prometheus                                          |

Example:

```sh
curl -X POST http://localhost:8080/api/v1/products -H 'Content-Type: application/json' \
  -d '{"sku":"HD-500","name":"Headphones","price":59.99,"stock":10}'
```

### Production practices in this project

- **Layered code:** controller (HTTP) → service (business rules) → repository (storage interface). The in-memory repository can be swapped for a database without touching the API.
- **Validation** on every input; **RFC 9457 problem responses** (`application/problem+json`) for every error, with field errors, and no stack traces or internals sent to clients.
- **Health probes** and **graceful shutdown**: on `docker stop`, readiness goes down, in-flight requests finish, then the JVM exits.
- **Structured JSON logs** (ECS format) in the container, **metrics** for Prometheus, **build info** at `/actuator/info`.
- **Security headers**, virtual threads, response compression, config from environment variables.
- **Tests:** unit tests (`*Test`, no Spring) and integration tests (`*IT`, the real app over HTTP). The build fails below **70 % line coverage** (JaCoCo).
- **Docker image:** packages exactly the jar Jenkins tested, layered for fast rebuilds, small JRE base, non-root user, health check, JVM sized to the container's memory limit.
- **On the server:** read-only filesystem, no Linux capabilities, CPU/memory limits, log rotation, auto-restart.
- **Pipeline:** immutable `sha-xxxxxxx` image tag per commit, smoke test and vulnerability scan before publishing, only `main` is deployed, automatic rollback if the new release is unhealthy.

## Run it locally

Needs JDK 25 and Maven 3.9+ (or only Docker, see below).

```sh
mvn spring-boot:run              # http://localhost:8080
mvn test                         # unit tests
mvn verify                       # unit + integration tests + coverage check
```

With Docker only:

```sh
docker run --rm -v "$PWD":/src -w /src maven:3.9-eclipse-temurin-25 mvn -B package
docker build -t catalog-service .
docker run --rm -p 8080:8080 catalog-service
```

## Project layout

```
src/main/java/.../catalog/
  CatalogApplication.java          entry point
  product/                         Product, ProductRequest (validation), ProductService,
                                   ProductController, ProductRepository + in-memory version
  web/                             error handling, security headers
  config/                          clock and sample data
src/main/resources/
  application.yaml                 configuration
  static/                          the web page (HTML, CSS, JS)
src/test/java/                     unit tests (*Test) and integration tests (*IT)
Dockerfile                         runtime image
deploy/compose.yaml                how the app runs on the server
deploy/deploy.sh                   runs on the server: pull, restart, health check, roll back
Jenkinsfile                        the CI/CD pipeline
```

## The Jenkins pipeline

| Stage             | What it does                                                                 | Runs on            |
| ----------------- | ---------------------------------------------------------------------------- | ------------------ |
| **Checkout**      | Gets the code; the image tag is `sha-` plus the first 7 characters of the commit | every branch, PR   |
| **Build**         | `mvn package`: compiles and builds `target/app.jar` (archived in Jenkins)    | every branch, PR   |
| **Test**          | `mvn verify`: unit and integration tests, coverage check; test results shown in Jenkins | every branch, PR   |
| **Docker Image**  | Builds the image, starts it, checks readiness, API, non-root user, clean shutdown | every branch, PR   |
| **Security Scan** | Trivy: fails on HIGH or CRITICAL vulnerabilities that have a fix             | every branch, PR   |
| **Publish**       | Pushes `sha-xxxxxxx` and `latest` to the registry                            | `main` only        |
| **Deploy**        | Copies `deploy/` to the server over SSH and runs `deploy.sh`                 | `main` only        |

`deploy.sh` waits until the new container is healthy and ready. If it isn't, it starts the previous release again and fails the build, so a bad release never stays live.

## Set up the server (once)

A Linux server, such as an AWS EC2 instance, with **Docker Engine 25+** and the Compose plugin. Log in with your usual key (on EC2, your `.pem` key as `ubuntu` or `ec2-user`) and create a `deploy` user for Jenkins:

```sh
sudo useradd -m -s /bin/bash deploy
sudo usermod -aG docker deploy          # lets the deploy user run Docker
sudo mkdir -p /opt/catalog-service
sudo chown deploy:deploy /opt/catalog-service
```

Allow inbound **80** (the site) and **22** (SSH from your Jenkins server) in the firewall or EC2 security group. Unlike GitHub's runners, Jenkins has a fixed IP, so you can restrict SSH to the Jenkins server's IP. Attach an Elastic IP so the server address doesn't change. To use another port, copy `deploy/server.env.example` to `/opt/catalog-service/.env`.

> Membership in the `docker` group is root-equivalent. Use a server dedicated to this app.

Create an SSH key for Jenkins on your own computer, and install it through your existing login:

```sh
ssh-keygen -t ed25519 -N "" -C "jenkins-deploy" -f deploy_key

cat deploy_key.pub | ssh -i my-ec2-key.pem ubuntu@YOUR_SERVER_IP "sudo install -d -m 700 -o deploy -g deploy /home/deploy/.ssh && sudo tee -a /home/deploy/.ssh/authorized_keys > /dev/null && sudo chown deploy:deploy /home/deploy/.ssh/authorized_keys && sudo chmod 600 /home/deploy/.ssh/authorized_keys"

ssh -i deploy_key deploy@YOUR_SERVER_IP docker ps     # check: prints Docker's container list
ssh-keyscan -p 22 YOUR_SERVER_IP                      # host key, for the deploy-known-hosts credential
```

## Set up Jenkins

**1. Agent.** The agent that runs the build needs **Docker** and permission to use it (for example, the `jenkins` user in the `docker` group). No JDK or Maven is needed: Build and Test run inside the `maven:3.9-eclipse-temurin-25` container.

**2. Plugins.** Pipeline, Git, Credentials Binding, JUnit and Timestamper come with the suggested plugins. Also install **Docker Pipeline**.

**3. Credentials** (Manage Jenkins › Credentials › System › Global):

| ID                     | Kind                           | Value                                                                 |
| ---------------------- | ------------------------------ | --------------------------------------------------------------------- |
| `registry-credentials` | Username with password         | GitHub username + a personal access token (classic) with `write:packages` |
| `deploy-ssh-key`       | SSH Username with private key  | Username `deploy`, private key = contents of `deploy_key`             |
| `deploy-known-hosts`   | Secret text                    | Output of `ssh-keyscan`                                               |

**4. Placeholders.** In the `environment` block at the top of the [`Jenkinsfile`](Jenkinsfile):

| Setting       | Placeholder                                  | Replace with                                         |
| ------------- | -------------------------------------------- | ---------------------------------------------------- |
| `DEPLOY_HOST` | `CHANGE_ME_SERVER_IP`                        | Server IP or hostname. **Deploy is skipped until you change it.** |
| `DEPLOY_USER` | `deploy`                                     | SSH user on the server                               |
| `DEPLOY_PORT` | `22`                                         | SSH port                                             |
| `DEPLOY_PATH` | `/opt/catalog-service`                       | App folder on the server                             |
| `APP_URL`     | *(empty)*                                    | Optional public URL, checked after each deploy       |
| `IMAGE_NAME`  | `ghcr.io/cloudproclasses/jenkins-cicd-proj`  | Keep, or use Docker Hub: `docker.io/<user>/catalog-service` and `REGISTRY = 'docker.io'` |

Commit and push the change.

**5. Job.** New Item › **Multibranch Pipeline** › Branch Sources › GitHub › `https://github.com/cloudproclasses/jenkins-cicd-proj`. Jenkins finds the `Jenkinsfile`, builds every branch and pull request, and deploys `main`.

**6. Build on every push.** In GitHub, go to the repo's Settings › Webhooks › Add webhook. Set the payload URL to `https://YOUR_JENKINS/github-webhook/` and the content type to `application/json`, with just the push event. If Jenkins isn't reachable from the internet, set **Scan Multibranch Pipeline Triggers › Periodically if not otherwise run** to 1 minute instead.

Push a change to `main` and watch the stages run. Then open `http://YOUR_SERVER_IP/`: the version in the top bar is the new `sha-xxxxxxx`.

## Things to try

| Experiment                                                              | Result                                                         |
| ----------------------------------------------------------------------- | -------------------------------------------------------------- |
| Change the `<h1>` in `src/main/resources/static/index.html` and push      | New version is live after the pipeline                         |
| Break a rule in `ProductService` (e.g. remove the duplicate SKU check)  | **Test** fails, Jenkins shows the failing test                 |
| Delete a test so coverage drops below 70 %                              | **Test** fails on the JaCoCo coverage check                    |
| Remove `USER app` from the `Dockerfile`                                 | **Docker Image** smoke test fails: container runs as root      |
| Change both `FROM` lines to an old image, e.g. `eclipse-temurin:21.0.1_12-jre-alpine` | **Security Scan** most likely fails with known CVEs  |
| Add `JAVA_TOOL_OPTIONS: "-Xms700m -XX:+AlwaysPreTouch"` under `environment:` in `deploy/compose.yaml` | Passes CI, but uses more than the server's 512 MB limit: **Deploy** fails and rolls back |
| Open a pull request                                                     | Everything up to Security Scan runs; nothing is published or deployed |
| Run the job with **Build with Parameters › DEPLOY** unticked              | Builds and publishes without deploying                         |
