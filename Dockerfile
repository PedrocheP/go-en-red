# Servidor de Go en red, sin ventana.
#
#   docker compose --profile servidor up -d     servidor + MySQL (ver docker-compose.yml)
#   docker build -t go-servidor .               solo la imagen
#
# Primera etapa: compila y empaqueta con Maven. Segunda: solo el JRE y el JAR.
FROM maven:3.9-eclipse-temurin-25 AS compilacion
WORKDIR /fuente
# Primero solo los pom.xml, para que Docker guarde en caché las dependencias descargadas
COPY pom.xml .
COPY go-core/pom.xml go-core/
COPY go-ui/pom.xml go-ui/
COPY go-servidor/pom.xml go-servidor/
COPY go-cliente/pom.xml go-cliente/
COPY go-informes/pom.xml go-informes/
RUN mvn -q -B -pl go-servidor -am dependency:resolve-plugins dependency:resolve \
        -DexcludeGroupIds=es.uclm.go || true
COPY calidad ./calidad
COPY go-core/src go-core/src
COPY go-ui/src go-ui/src
COPY go-servidor/src go-servidor/src
# Solo el servidor y lo que necesita (go-core y go-ui); deja target/go-servidor.jar
RUN mvn -q -B -pl go-servidor -am package -DskipTests

FROM eclipse-temurin:25-jre
WORKDIR /go
COPY --from=compilacion /fuente/target/go-servidor.jar /go/go-servidor.jar
# El registro de actividad se guarda en /go/logs (se puede montar un volumen)
EXPOSE 5000
# Sin ventana. La base de datos se indica con GO_DB_URL, GO_DB_USUARIO y GO_DB_CONTRASENA
ENTRYPOINT ["java", "-jar", "/go/go-servidor.jar", "--sin-ventana"]
