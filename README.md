# jenkins-cicd-proj: catalog-service

A production-style **Java / Spring Boot** web application (a small product catalog with a web page and a REST API), built, tested and deployed by a **Jenkins** pipeline.

```
git push ─► Jenkins: Build ─────────► Test ─────► Deploy to EC2
                     mvn package      mvn test    copy the jar over SSH, restart it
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
- **Health probes** and **graceful shutdown**: on stop, readiness goes down, in-flight requests finish, then the JVM exits.
- **Metrics** for Prometheus and **build info** at `/actuator/info`.
- **Security headers**, virtual threads, response compression, config from environment variables.
- **Tests:** unit tests (`*Test`, no Spring) and integration tests (`*IT`, the real app over HTTP). `mvn verify` fails below **70 % line coverage** (JaCoCo).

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
Jenkinsfile                        the CI/CD pipeline: Build, Test, Deploy to EC2
Dockerfile                         optional: run the app as a container
deploy/                            optional: Docker-based server deployment, not used by the Jenkinsfile
```

## The Jenkins pipeline

The [`Jenkinsfile`](Jenkinsfile) has three stages:

| Stage             | Command                          | What it does                                                |
| ----------------- | -------------------------------- | ----------------------------------------------------------- |
| **Build**         | `mvn clean package -DskipTests`  | Compiles the code and builds `target/app.jar`               |
| **Test**          | `mvn test`                       | Runs the unit tests; a failing test stops the pipeline      |
| **Deploy to EC2** | `scp` + `ssh`                    | Copies the jar to the server, stops the old app, starts the new one |

Run `mvn verify` locally to also run the integration tests and the coverage check.

## Set up the EC2 server (once)

On the EC2 instance (Ubuntu), install Java 25 and create the app folder:

```sh
sudo apt update
sudo apt install -y openjdk-25-jre-headless
mkdir -p /home/ubuntu/app
```

In the instance's security group, allow inbound **8080** (the app) and **22** (SSH) from your Jenkins server.

## Set up Jenkins (once)

1. **Tools on the Jenkins agent:** JDK 25 and Maven 3.9+, so `mvn` works in a shell.
2. **Plugin:** install **SSH Agent** (Manage Jenkins › Plugins).
3. **Credential:** Manage Jenkins › Credentials › Add › **SSH Username with private key**:
   - ID: `ec2-app-ssh-key`
   - Username: `ubuntu`
   - Private key: the contents of your EC2 `.pem` key pair file
4. **Placeholder:** in the `Jenkinsfile`, replace `YOUR_TARGET_EC2_PUBLIC_IP` with the server's public IP. Commit and push.
5. **Job:** New Item › **Pipeline** › Pipeline script from SCM › Git › `https://github.com/cloudproclasses/jenkins-cicd-proj.git`, branch `*/main`, script path `Jenkinsfile`.
6. **Build on every push:** in the job, tick **GitHub hook trigger for GITScm polling**. Then in GitHub, go to the repo's Settings › Webhooks and add `https://YOUR_JENKINS/github-webhook/`. If Jenkins isn't reachable from the internet, tick **Poll SCM** with `H/2 * * * *` instead.

Push a change, let the pipeline finish, and open `http://YOUR_TARGET_EC2_PUBLIC_IP:8080/`.

On the server, the app log is at `/home/ubuntu/app/app.log`:

```sh
tail -f /home/ubuntu/app/app.log
```

## Things to try

| Experiment                                                             | Result                                          |
| ---------------------------------------------------------------------- | ----------------------------------------------- |
| Change the `<h1>` in `src/main/resources/static/index.html` and push     | New page is live after the pipeline             |
| Break a rule in `ProductService` (e.g. remove the duplicate SKU check) | **Test** fails and nothing is deployed          |
| Add a compile error to any Java file                                   | **Build** fails                                 |
| Use a wrong IP in `EC2_HOST`                                           | **Deploy to EC2** fails; the old app keeps running |
