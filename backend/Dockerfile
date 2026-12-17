FROM bellsoft/liberica-openjdk-debian:25 AS builder
WORKDIR /workspace

COPY mvnw ./
COPY .mvn ./.mvn
COPY pom.xml ./
COPY main/pom.xml main/pom.xml
COPY auth/pom.xml auth/pom.xml
COPY commons/pom.xml commons/pom.xml
COPY user/pom.xml user/pom.xml
COPY organization/pom.xml organization/pom.xml

COPY main/src main/src
COPY auth/src auth/src
COPY commons/src commons/src
COPY user/src user/src
COPY organization/src organization/src

RUN chmod +x mvnw \
    && ./mvnw -B -pl main -am package -DskipTests \
    && java -Djarmode=tools -jar main/target/main-1.0-SNAPSHOT.jar extract --destination /app

FROM bellsoft/liberica-openjdk-debian:25
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# Create a dedicated system group and user for the app. The arguments keep the
# account minimal: --system avoids a regular login account, --no-create-home
# skips an unnecessary home directory, and --shell /usr/sbin/nologin prevents
# interactive shell access. Running as this non-root user reduces container risk.
RUN groupadd --system spring && useradd --system --gid spring --no-create-home --shell /usr/sbin/nologin spring

WORKDIR /app
COPY --from=builder --chown=spring:spring /app /app

USER spring:spring
EXPOSE 8080
ENTRYPOINT ["java", "-Dspring.aot.enabled=true", "-jar", "main-1.0-SNAPSHOT.jar"]
