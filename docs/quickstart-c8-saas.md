---
title: Camunda Platform 8 as SaaS
---

If you start with a Camunda Platform 8, operated as SaaS, the following configuration is applicable for you.

First add the corresponding adapter to your project's classpath. Set `process-engine-adapter-camunda-platform-c8.version` to
the adapter version you want to use and `camunda.version` to the Camunda 8 version listed for it in the
[compatibility table](https://github.com/bpm-crafters/process-engine-adapters-camunda-8#compatibility):

```xml 
<dependencies>
    <dependency>
      <groupId>dev.bpm-crafters.process-engine-adapters</groupId>
      <artifactId>process-engine-adapter-camunda-platform-c8-spring-boot-starter</artifactId>
      <version>${process-engine-adapter-camunda-platform-c8.version}</version>
    </dependency>

    <!-- We need the camunda client too -->
    <dependency>
      <groupId>io.camunda</groupId>
      <artifactId>camunda-spring-boot-starter</artifactId>
      <version>${camunda.version}</version>
    </dependency>

    <!-- Only needed up to and including adapter version 2026.11.1, later versions bring it along -->
    <dependency>
      <groupId>com.fasterxml.jackson.module</groupId>
      <artifactId>jackson-module-kotlin</artifactId>
    </dependency>
</dependencies>
```

Declare `org.springframework.boot:spring-boot-starter-validation` in your application if you use Bean Validation.
The adapter declares it as an optional dependency.

Configure the adapter in your application properties:

```yaml

dev:
  bpm-crafters:
    process-api:
      adapter:
        c8:
          enabled: true
          service-tasks:
            delivery-strategy: subscription
            worker-id: worker
          user-tasks:
            delivery-strategy: subscription_refreshing
            schedule-delivery-fixed-rate-in-seconds: 5 # every 5 seconds

camunda:
  client:
    mode: saas
    cloud:
      region: ${ZEEBE_REGION}
      cluster-id: ${ZEEBE_CLUSTER_ID}
    auth:
      client-id: ${ZEEBE_CLIENT_ID}
      client-secret: ${ZEEBE_CLIENT_SECRET}

```
