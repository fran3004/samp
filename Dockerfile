# Etapa 1: compilación con Maven y JDK 25 LTS
FROM eclipse-temurin:25-jdk AS build
WORKDIR /app
COPY pom.xml .
COPY .mvn .mvn
COPY mvnw .
RUN chmod +x mvnw && ./mvnw dependency:go-offline -B
COPY src src
RUN ./mvnw package -DskipTests -B

# Etapa 2: ejecución ligera con usuario no-root y límites de memoria para Render Free (512 MB)
FROM eclipse-temurin:25-jre
WORKDIR /app
RUN groupadd --system samp && useradd --system --gid samp samp
COPY --from=build --chown=samp:samp /app/target/samp-*.jar app.jar
USER samp
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75.0", "-Djava.security.egd=file:/dev/./urandom", "-jar", "app.jar"]
