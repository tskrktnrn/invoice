# ---- build ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -B -ntp dependency:go-offline
COPY src/ src/
# Tests run in CI (they need a database); the image build only packages.
RUN ./mvnw -B -ntp clean package -DskipTests

# ---- runtime ----
FROM eclipse-temurin:21-jre
# Fixed uid/gid: the owner of the mounted upload folder must match (chown 10001:10001 on the host).
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --home /app app \
 && mkdir -p /app /mnt/uploads && chown -R app:app /app /mnt/uploads
WORKDIR /app
COPY --from=build /src/target/invoice-*.war /app/invoice.war
USER app
EXPOSE 8080
# prod = errors without details, 2 h session. Behind a TLS proxy (Azure, Nginx) add ",azure" to the profiles:
# SPRING_PROFILES_ACTIVE=prod,azure (secure cookie, forwarded headers).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75" \
    SPRING_PROFILES_ACTIVE=prod \
    SERVER_PORT=8080 \
    INVOICE_UPLOAD_DIR=/mnt/uploads
ENTRYPOINT ["java", "-jar", "/app/invoice.war"]
