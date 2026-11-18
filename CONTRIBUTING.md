# Cómo contribuir

¡Gracias por querer mejorar Go en red! Cualquier ayuda vale: avisar de un fallo, proponer una idea,
mejorar la documentación o mandar código.

## Avisar de un fallo o proponer una idea

Abre un [issue](../../issues/new/choose) con la plantilla que corresponda. Para un fallo ayuda mucho:
la versión (`--version` o «Acerca de»), el sistema, qué hiciste, qué esperabas y qué pasó, y el
registro del servidor (`logs/`) si tiene que ver con la red.

Los **fallos de seguridad** no van en un issue público: mira [SECURITY.md](SECURITY.md).

## Preparar el entorno

- Java 25 y Maven (el proyecto trae `./mvnw`; con [mise](https://mise.jdx.dev/) se instalan solos
  las versiones de `mise.toml`).
- MySQL 8 con la base de datos de `sql/juego_go.sql`. Lo más rápido: `docker compose up -d mysql`.
- Para entrenar la red neuronal (opcional): Python con [uv](https://docs.astral.sh/uv/), ver
  [`ia-entrenamiento/README.md`](ia-entrenamiento/README.md).

```sh
./mvnw verify          # compila, pasa los tests y comprueba la calidad (como la CI)
./mvnw package -DskipTests && ./cliente.sh
```

Los tests de ventanas necesitan pantalla (en Linux sin ella: `xvfb-run -a ./mvnw verify`).

## Normas del código

El proyecto tiene un estilo propio; `./mvnw verify` comprueba la mayor parte (Checkstyle, SpotBugs
y una cobertura mínima de JaCoCo, con las reglas en `calidad/`).

- **Todo en español**: nombres, Javadoc, comentarios y mensajes de commit.
- Cada clase ordena sus partes con los comentarios `// Constantes`, `// Atributos`,
  `// Constructores`, `// Metodos` y `// Getters`.
- **Un test por clase** (`MiClaseTest`), con JUnit 5. Un cambio sin test no suele entrar.
- Las ventanas son Swing. El protocolo de red es de texto, una línea por mensaje
  ([`docs/protocolo.md`](docs/protocolo.md)): si lo cambias, sube `Protocol.VERSION`.
- En el servidor, toda la lógica de la sala va con un único cerrojo (`Sala`) y **nunca** se hace
  nada lento dentro (ni red ni MySQL).
- Líneas de 120 caracteres como mucho y llaves siempre, también en los `if` de una línea.

## Mandar un cambio (pull request)

1. Haz un fork y una rama a partir de `master` con un nombre que diga lo que hace.
2. Commits pequeños, con mensajes en español que expliquen el porqué.
3. Comprueba que `./mvnw verify` pasa y, si cambia algo visible, actualiza el README, la
   documentación (`docs/`) y [CHANGELOG.md](CHANGELOG.md) (sección «Sin publicar»).
4. Abre el pull request contra `master` y rellena la plantilla. La CI lo comprobará sola.

Al contribuir aceptas que tu aportación se publique con la misma licencia doble del proyecto
(MIT o Apache-2.0, a elegir), sin condiciones añadidas.

Este proyecto sigue un [código de conducta](CODE_OF_CONDUCT.md): al participar, te comprometes a respetarlo.
