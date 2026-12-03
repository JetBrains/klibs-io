# Troubleshooting

## Application fails to start when connected to VPN

If you are using a VPN (like Cloudflare Zero Trust), the application might fail to start due to connection errors with the Postgres database.

**Symptom:** Cannot connect to the local Postgres container when the VPN is on. The connection works fine when the VPN is off.

**Cause:** Docker Compose creates a dedicated network (e.g., `172.18.x.x`) which is routed through the VPN tunnel instead of staying local.

**Solution:**
1. Add the network of the Postgres container to the list of excluded networks in VPN settings. If you are using a company-managed Cloudflare Zero Trust, ask IT to add it for you (write on the #it-cloudflare-zero-trust channel on Slack).
2. If it still doesn't work, check which networks are excluded (for Cloudflare you can use `warp-cli settings` command). If it is only the default Docker network (`172.17.0.0/16`), add the following line to your `docker-compose.yml`:

```yaml
services:
  postgres:
    # ...
    network_mode: bridge
    # ...
 ```

## Local build fails with HTTP 429 from Maven Central

If Maven Central starts rate-limiting your requests, a local build may fail while downloading artifacts.

**Symptom:** A local `./kotlin build` (or any other task that downloads artifacts) fails with an HTTP 429 `Too Many Requests` error from `repo1.maven.org`.

**Cause:** Maven Central rate-limits direct requests. By default, the Kotlin Toolchain downloads both project dependencies and its own tooling artifacts (e.g. `spring-boot-loader`) directly from `repo1.maven.org`.

**Solution:** Route all Maven Central downloads through the JetBrains cache redirector by setting the `KOTLIN_DEFAULT_MAVEN_CENTRAL_URL` environment variable (CI already sets it — see `.github/workflows/build-with-test.yaml` and `skaffold.yaml`):

1. To apply it to all local builds, add the export to your shell profile (`~/.zshenv`, `~/.zshrc`, or `~/.bashrc`):

```sh
export KOTLIN_DEFAULT_MAVEN_CENTRAL_URL=https://cache-redirector.jetbrains.com/repo1.maven.org/maven2
```

2. For a one-off build, prefix the command:

```sh
KOTLIN_DEFAULT_MAVEN_CENTRAL_URL=https://cache-redirector.jetbrains.com/repo1.maven.org/maven2 ./kotlin build
```

Note: on macOS, processes launched from the IDE (or any other GUI app) don't read shell profiles. Either run the build from a terminal, or execute `launchctl setenv KOTLIN_DEFAULT_MAVEN_CENTRAL_URL https://cache-redirector.jetbrains.com/repo1.maven.org/maven2` (effective until the next logout or reboot).
