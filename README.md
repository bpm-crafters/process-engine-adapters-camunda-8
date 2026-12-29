# Process Engine Adapter Camunda 8


[![incubating](https://img.shields.io/badge/lifecycle-INCUBATING-orange.svg)](https://github.com/holisticon#open-source-lifecycle)
[![Development branches](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/actions/workflows/development.yml/badge.svg)](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/actions/workflows/development.yml)
[![Maven Central Version](https://img.shields.io/maven-central/v/dev.bpm-crafters.process-engine-adapters/process-engine-adapter-camunda-platform-c8-bom)](https://maven-badges.herokuapp.com/maven-central/dev.bpm-crafters.process-engine-adapters/process-engine-adapter-camunda-platform-c8-bom)
[![Camunda Platform 8](https://img.shields.io/badge/Compatible%20with-Camunda%20Platform%208-26d07c)](https://img.shields.io/badge/Compatible%20with-Camunda%20Platform%208-26d07c)


## Purpose of the library

This library provides an adapter implementation of Process Engine API for Camunda 8 process engine.

## Compatibility

| Adapter-8 Version                                                                                             | Camunda 8 Version | API Version |
|---------------------------------------------------------------------------------------------------------------|-------------------|-------------|
| [2026.11.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.11.01)        | 8.10.12           | 1.8         |
| [2026.09.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.09.1)         | 8.9.18            | 1.7         |
| [2026.07.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.07.1)         | 8.9.11            | 1.7         |
| [2026.06.2](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.06.2)         | 8.9.9             | 1.7         |
| [2026.06.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.06.1)         | 8.9.6             | 1.6         |
| [2026.05.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.05.1)         | 8.9.5             | 1.5         |
| [2026.04.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.04.1)         | 8.8.21            | 1.5         |
| [2026.02.2](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.02.2)         | 8.8.14            | 1.5         |
| [2026.02.1](https://github.com/bpm-crafters/process-engine-adapters-camunda-8/releases/tag/2026.02.1)         | 8.8.14            | 1.5         |
| 2026.01.1                                                                                                     | 8.8.0             | 1.5         |
| 2025.11.1                                                                                                     | 8.8.3             | 1.4         |
| 2025.05.2                                                                                                     | 8.7.3             | 1.2         |
| 2025.05.1                                                                                                     | 8.7.2             | 1.1         |
| 2025.04.1                                                                                                     | 8.6.12            | 1.0         |

## 📚 Documentation

The documentation can be found [here](https://bpm-crafters.github.io/process-engine-api-docs/stable/) or in its
respective [repository](https://github.com/bpm-crafters/process-engine-api-docs).

## Usage

### Spring Boot

If you want to start usage, please add the adapter starter to your Maven project:

```xml
<dependency>
  <groupId>dev.bpm-crafters.process-engine-adapters</groupId>
  <artifactId>process-engine-adapter-camunda-platform-c8-spring-boot-starter</artifactId>
  <version>${process-engine-adapter-camunda-platform-c8.version}</version>
</dependency>
```

The adapter starter is meant to be used together with the Camunda Spring Boot starter:

```xml
<dependency>
  <groupId>io.camunda</groupId>
  <artifactId>camunda-spring-boot-starter</artifactId>
</dependency>
```

For Spring Boot 3 projects, use the Spring Boot 3 Camunda starter instead:

```xml
<dependency>
  <groupId>io.camunda</groupId>
  <artifactId>camunda-spring-boot-3-starter</artifactId>
</dependency>
```

For Spring Boot 3, you currently also need to add Apache HttpComponents explicitly in the versions used by the
working `examples/java-c8-sb3` sample. Look up the versions of `httpclient5` and `httpcore5` in
[`examples/java-c8-sb3/pom.xml`](examples/java-c8-sb3/pom.xml) and set them as the properties `httpclient5.version`
and `httpcore5.version` in your own POM:

```xml
<dependency>
  <groupId>org.apache.httpcomponents.client5</groupId>
  <artifactId>httpclient5</artifactId>
  <version>${httpclient5.version}</version>
</dependency>
<dependency>
  <groupId>org.apache.httpcomponents.core5</groupId>
  <artifactId>httpcore5</artifactId>
  <version>${httpcore5.version}</version>
</dependency>
<dependency>
  <groupId>org.apache.httpcomponents.core5</groupId>
  <artifactId>httpcore5-h2</artifactId>
  <version>${httpcore5.version}</version>
</dependency>
```

### Quarkus

Use the Quarkus extension for CDI wiring and task delivery:

```xml
<dependency>
  <groupId>dev.bpm-crafters.process-engine-adapters</groupId>
  <artifactId>process-engine-adapter-camunda-platform-c8-quarkus</artifactId>
  <version>${process-engine-adapter-camunda-platform-c8.version}</version>
</dependency>
```

The JVM-only Quarkus extension targets Quarkus 3.37.3+, requires Java 21 for the lifecycle bridge
and includes the official Camunda Java Client transitively.

See the [Quarkus guide](docs/quarkus.md) for local installation and configuration, and the
[follow-up plan](docs/quarkus-follow-ups.md) for work outside this feature.

## Anatomy

The library contains of the following Maven modules:

- `process-engine-adapter-camunda-platform-c8-core`: framework-independent Camunda 8 adapter implementation
- `process-engine-adapter-camunda-platform-c8-spring-boot-starter`: Spring Boot wiring for the adapter
- `process-engine-adapter-camunda-platform-c8-quarkus`: Quarkus extension runtime (`engine-adapter/c8-quarkus/runtime`), which pulls in the [standalone Quarkus lifecycle bridge](https://github.com/bpm-crafters/process-engine-api-lifecycle-quarkus)
- `process-engine-adapter-camunda-platform-c8-quarkus-deployment`: Quarkus build-time integration, resolved automatically (`engine-adapter/c8-quarkus/deployment`)
- `engine-adapter/c8-quarkus/integration-tests`: non-published JVM verification application
- `process-engine-adapter-camunda-platform-c8-bom`: Maven BOM with providing dependencies and versions

and provide other required dependencies, such as `camunda-spring-boot-starter` or
`camunda-spring-boot-3-starter`.

If you want to rely on versions we used during creation of this library, you may want to import the BOM:

```xml
<dependency>
  <groupId>dev.bpm-crafters.process-engine-adapters</groupId>
  <artifactId>process-engine-adapter-camunda-platform-c8-bom</artifactId>
  <version>${process-engine-adapter-camunda-platform-c8.version}</version>
  <scope>import</scope>
  <type>pom</type>
</dependency>
```
