# Imagen de produccion de la API (incluye la interfaz web estatica). Construir desde la raiz del proyecto:
#   docker build -t premium-erp-colegio .
# Si el tag de Maven con JDK 25 no existe aun en tu registro, usa uno disponible (3.9-eclipse-temurin-25 o similar).
FROM maven:3.10.0-eclipse-temurin-27 AS build
WORKDIR /src
COPY backend/pom.xml .
RUN mvn -B -q dependency:go-offline
COPY backend/src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 1001 --create-home erp && mkdir -p /app/logs && chown -R erp /app
WORKDIR /app
COPY --from=build /src/target/*.jar app.jar
USER erp
EXPOSE 5090
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
  CMD bash -c 'exec 3<>/dev/tcp/127.0.0.1/5090 && printf "GET /actuator/health HTTP/1.0\r\n\r\n" >&3 && grep -q "\"UP\"" <&3' || exit 1
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Duser.timezone=America/Lima"
ENTRYPOINT ["java", "-jar", "app.jar"]
