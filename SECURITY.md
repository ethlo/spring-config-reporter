# Security policy

## Supported versions

Security fixes are made on the latest release.

## Reporting a vulnerability

Please do not open a public issue. Report it privately through GitHub instead: on the repository's **Security** tab, choose **Report a vulnerability**.

Spring Config Reporter logs configuration values at startup and can expose them through the `configusage` actuator endpoint. Values whose keys look sensitive (password, secret, key, token, credential) and passwords in URIs are masked by default. Add your own key fragments with `config-reporter.additional-keys-to-mask`, or set `config-reporter.show-values=NEVER`. Secure the endpoint like the `env` endpoint.
