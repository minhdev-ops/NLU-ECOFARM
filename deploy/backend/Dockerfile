# syntax=docker/dockerfile:1

# ---- Stage 1: build WAR ----
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY ecofarm_backend/ /src/
RUN mvn -q -B -DskipTests package

# ---- Stage 2: WildFly runtime ----
FROM debian:bookworm-slim
ENV DEBIAN_FRONTEND=noninteractive \
    WILDFLY_VERSION=36.0.1.Final \
    WILDFLY_HOME=/opt/wildfly \
    LANG=C.UTF-8
RUN apt-get update \
 && apt-get install -y --no-install-recommends curl tar gzip openjdk-17-jdk-headless gettext-base \
 && rm -rf /var/lib/apt/lists/*
RUN curl -fsSL "https://github.com/wildfly/wildfly/releases/download/${WILDFLY_VERSION}/wildfly-${WILDFLY_VERSION}.tar.gz" -o /tmp/wildfly.tar.gz \
 && tar -xzf /tmp/wildfly.tar.gz -C /opt \
 && mv "/opt/wildfly-${WILDFLY_VERSION}" "${WILDFLY_HOME}" \
 && rm /tmp/wildfly.tar.gz
# Liquibase CLI: migrate schema luc container start (entrypoint)
RUN curl -fsSL "https://github.com/liquibase/liquibase/releases/download/v4.29.2/liquibase-4.29.2.tar.gz" -o /tmp/liquibase.tar.gz \
 && mkdir -p /opt/liquibase \
 && tar -xzf /tmp/liquibase.tar.gz -C /opt/liquibase \
 && rm /tmp/liquibase.tar.gz
COPY --from=build /src/target/classes/db /opt/liquibase/changelog/db
# PostgreSQL JDBC module (WAR khai bao org.postgresql.postgresql trong jboss-deployment-structure.xml)
COPY deploy/backend/postgresql-module/ /opt/wildfly/modules/org/postgresql/postgresql/main/
# JDBC driver jar trong deployments/ de WildFly auto-register driver ma ecofarm-ds.xml tro toi
COPY deploy/backend/deployments/postgresql-42.7.14.jar ${WILDFLY_HOME}/standalone/deployments/postgresql-42.7.14.jar
# WAR
COPY --from=build /src/target/ecofarm_backend-1.0-SNAPSHOT.war ${WILDFLY_HOME}/standalone/deployments/ROOT.war
# DataSource template + entrypoint
COPY deploy/backend/ecofarm-ds.xml.template /opt/ecofarm-ds.xml.template
COPY deploy/backend/entrypoint.sh /usr/local/bin/entrypoint.sh
RUN chmod +x /usr/local/bin/entrypoint.sh
EXPOSE 8080 9990
ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
