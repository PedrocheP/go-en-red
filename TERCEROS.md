# Software de terceros

Go en red se distribuye con licencia MIT o Apache-2.0, a elegir (ver [README](README.md#licencia)).
Los programas que se publican llevan dentro, además, el software de otros que se lista aquí, cada uno
con su propia licencia. Todas permiten distribuirlo así.

## En `go-servidor.jar`

| Biblioteca | Versión | Licencia | Para qué |
|---|---|---|---|
| [MySQL Connector/J](https://dev.mysql.com/doc/connector-j/en/) | 9.6.0 | [GPLv2 con la Universal FOSS Exception 1.0](https://oss.oracle.com/licenses/universal-foss-exception/) | Hablar con MySQL |
| [Protocol Buffers](https://protobuf.dev/) (la usa Connector/J) | 4.31.1 | [BSD-3-Clause](https://github.com/protocolbuffers/protobuf/blob/main/LICENSE) | — |
| [HikariCP](https://github.com/brettwooldridge/HikariCP) | 7.1.0 | [Apache-2.0](https://www.apache.org/licenses/LICENSE-2.0) | Pool de conexiones |
| [Logback](https://logback.qos.ch/) (classic y core) | 1.6.7 | [EPL-2.0 o LGPL-2.1](https://logback.qos.ch/license.html), a elegir | Registro de actividad |
| [SLF4J API](https://www.slf4j.org/) | 2.0.17 | [MIT](https://www.slf4j.org/license.html) | Registro de actividad |

La Universal FOSS Exception de Connector/J permite distribuirlo junto con programas de código abierto
con otras licencias, como esta. Para Logback se usa la LGPL-2.1: la biblioteca va sin modificar y
se puede sustituir por otra versión dentro del JAR.

## En `go-cliente.jar`

Nada de terceros: solo el código de Go en red y la biblioteca estándar de Java.

## En los instaladores

Llevan, además de `go-cliente.jar`, una copia recortada de **Eclipse Temurin** (OpenJDK) 25:
[GPLv2 con Classpath Exception](https://openjdk.org/legal/gplv2+ce.html). La Classpath Exception
permite distribuir un programa junto con Java sin que el programa pase a ser GPL. Los avisos legales
de cada módulo de Java van dentro de la instalación, en `runtime/legal/` (en Mac,
`Contents/runtime/Contents/Home/legal/`).

## Solo para compilar y probar (no se distribuyen)

JUnit 5 (EPL-2.0), JaCoCo (EPL-2.0), SpotBugs (LGPL-2.1), Checkstyle (LGPL-2.1), Maven y sus
plugins (Apache-2.0). Para entrenar la red neuronal: PyTorch (BSD-3-Clause) y NumPy (BSD-3-Clause).

## Lo que es propio

El código, la red neuronal (`red9.bin`, entrenada con partidas del propio programa), los patrones de
la IA, los sonidos (se fabrican con código en `Sonidos`), el icono (`IconoPrograma`) y las capturas
son de este proyecto y tienen su misma licencia.
