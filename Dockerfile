# Servidor de Go en red, sin ventana.
#
#   docker compose --profile servidor up -d     servidor + MySQL (ver docker-compose.yml)
#   docker build -t go-servidor .               solo la imagen
#
# Primera etapa: compila y empaqueta con Maven. Segunda: solo el JRE y el JAR.
FROM maven:3.9-eclipse-temurin-25 AS compilacion
WORKDIR /fuente
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B package -DskipTests

FROM eclipse-temurin:25-jre
WORKDIR /go
COPY --from=compilacion /fuente/target/go-servidor.jar /go/go-servidor.jar
# El registro de actividad se guarda en /go/logs (se puede montar un volumen)
EXPOSE 5000
# Sin ventana. La base de datos se indica con GO_DB_URL, GO_DB_USUARIO y GO_DB_CONTRASENA
ENTRYPOINT ["java", "-jar", "/go/go-servidor.jar", "--sin-ventana"]
