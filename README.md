# OpiCalc Java SDK

A server-side Java client for OpiCalc's clinical reference API. It uses the
Java HTTP client and Jackson for JSON. Java 11 or newer is required.

## Install from JitPack

Add the JitPack repository and dependency to your Maven project.

```xml
<repositories>
  <repository>
    <id>jitpack</id>
    <url>https://jitpack.io</url>
  </repository>
</repositories>
<dependencies>
  <dependency>
    <groupId>com.github.jjingofarouk</groupId>
    <artifactId>opicalc-java</artifactId>
    <version>v1.0.0</version>
  </dependency>
</dependencies>
```

For Gradle, add `maven { url 'https://jitpack.io' }` to repositories and
`implementation 'com.github.jjingofarouk:opicalc-java:v1.0.0'` to dependencies.
The [JitPack artifact](https://jitpack.io/#jjingofarouk/opicalc-java/v1.0.0)
was resolved and compiled in a separate Maven consumer.

## Build and install locally

```bash
git clone https://github.com/jjingofarouk/opicalc-java.git
cd opicalc-java
mvn verify
mvn install
```

Then add the local Maven dependency to your project.

```xml
<dependency>
  <groupId>io.github.jjingofarouk</groupId>
  <artifactId>opicalc-java</artifactId>
  <version>1.0.0</version>
</dependency>
```

The local coordinates above resolve after `mvn install`. The release JAR is also available on GitHub. Maven Central publication requires a separate verified publisher account.

## Quickstart

Create a [sandbox key](https://www.opicalc.com/developers/sandbox?utm_source=github&utm_medium=developer_referral&utm_campaign=java_sdk&utm_content=readme)
and set `OPICALC_API_KEY` in your server environment.

```java
import com.opicalc.sdk.OpiCalcClient;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Map;

OpiCalcClient client = new OpiCalcClient(System.getenv("OPICALC_API_KEY"));
JsonNode drugs = client.searchDrugs("amoxicillin", 10);
JsonNode monograph = client.drug("amoxicillin", List.of("dosing", "warnings"));
JsonNode interaction = client.interaction("warfarin", "aspirin");
JsonNode score = client.compute("egfr-ckd-epi-2021",
    Map.of("creatinine_mg_dl", 1.2, "age_years", 58, "sex", "female"));
```

Use `client.screen(List.of("warfarin", "aspirin"))` for batch screening,
`client.guidelines("hypertension", "uganda")` for guideline search, and
`client.usage()` for usage. Endpoint access depends on your plan.

## Errors and data handling

`ApiException` exposes the HTTP status, API code, request ID and retry-after
header when available. Transport failures and invalid responses raise
`IllegalStateException`. Requests do not follow redirects. Keep keys on the
server and avoid logging clinical inputs. Use synthetic data for evaluation.
Clinical results require review against the source and local guidance.

[API documentation](https://www.opicalc.com/developers/docs?utm_source=github&utm_medium=developer_referral&utm_campaign=java_sdk&utm_content=docs_readme) ·
[Data handling](https://www.opicalc.com/developers/data-handling) ·
[Contact](mailto:hello@opicalc.com)

## Tests

`mvn verify` runs local HTTP-server tests without an API key or patient data.
Licensed under MIT.

## Maven Central release preparation

The `central-release` profile builds source and Javadoc artifacts and signs
them during verification. Configure a verified `io.github.jjingofarouk`
namespace, a Central Portal token under server ID `central` in your private
Maven settings, and a GPG signing key before running
`mvn -Pcentral-release deploy`. Automatic publication is disabled, so the
validated deployment must be reviewed and published in the Central Portal.
Never commit credentials or private signing keys.
