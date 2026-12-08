# Image run by Azure App Service (Linux container), the same image in test and in production.

# ---- build ----
FROM eclipse-temurin:21-jdk AS build
# Application Insights Java agent: monitoring with no code change, active when APPLICATIONINSIGHTS_CONNECTION_STRING
# is set (App Service setting). Taken from Maven Central (checksums verified by Maven).
ARG APPLICATIONINSIGHTS_AGENT_VERSION=3.7.10
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -ntp dependency:go-offline \
 && ./mvnw -B -ntp dependency:copy \
      -Dartifact=com.microsoft.azure:applicationinsights-agent:${APPLICATIONINSIGHTS_AGENT_VERSION} \
      -DoutputDirectory=/src/agent -Dmdep.stripVersion=true
COPY src/ src/
# Tests run in CI (they need a database); the image build only packages.
RUN ./mvnw -B -ntp clean package -DskipTests

# ---- runtime ----
FROM eclipse-temurin:21-jre
# Non-root user. /app stays owned by root: the application cannot change its own code or configuration.
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --home /app --no-create-home app \
 && mkdir -p /mnt/uploads && chown app:app /mnt/uploads
WORKDIR /app
COPY --from=build /src/target/invoice-*.jar /app/invoice.jar
COPY --from=build /src/agent/applicationinsights-agent.jar /app/applicationinsights-agent.jar
USER app
EXPOSE 8080
# /mnt/uploads: the Azure Files share mounted by App Service (attachments).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -javaagent:/app/applicationinsights-agent.jar" \
    SPRING_PROFILES_ACTIVE=prod \
    SERVER_PORT=8080 \
    INVOICE_UPLOAD_DIR=/mnt/uploads
ENTRYPOINT ["java", "-jar", "/app/invoice.jar"]
