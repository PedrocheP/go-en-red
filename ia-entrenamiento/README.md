# Entrenamiento de la red neuronal (nivel Experta)

La IA Experta es una red neuronal propia, al estilo de AlphaGo Zero pero en pequeño, para 9x9.
Se **entrena** aquí, en Python con PyTorch (en la CPU, sin tarjeta gráfica), y se **usa** en Java
puro (`RedNeuronal` + `IAPuct` en `go-core`): el juego no necesita Python ni ninguna librería nueva.

```
 GeneradorPartidas (Java)        entrenar.py (PyTorch)        exportar.py          RedNeuronal + IAPuct (Java)
 IA juega contra sí misma  ──►   red residual: política,  ──► formato propio  ──►  nivel Experta del juego
 datos/…/lote-00001.bin          valor y propiedad            red9.bin
```

## Puesta en marcha

Hace falta [uv](https://docs.astral.sh/uv/). Él solo instala Python y PyTorch (versión CPU) en `.venv/`:

```bash
cd ia-entrenamiento
uv sync
```

## 1. Generar partidas

Desde la carpeta raíz del proyecto, con `go-core` compilado (`./mvnw -pl go-core compile`):

```bash
java -cp go-core/target/classes es.uclm.go.common.ia.GeneradorPartidas \
     ia-entrenamiento/datos/dificil 300 20 2500 11
#    carpeta                       lotes, partidas por lote, simulaciones por jugada, hilos
```

Juega el nivel Difícil (Monte Carlo con patrones) contra sí mismo. Cada lote es un fichero y
usa su número como semilla: si se corta, se vuelve a lanzar igual y continúa por donde iba.
Las 12 primeras jugadas de cada partida se eligen al azar según las visitas, para que las
partidas no se repitan.

De cada posición se guarda:

| Dato | Qué es |
|---|---|
| Entrada | 10 planos de 9x9 (ver abajo) |
| Política | visitas de cada jugada en la búsqueda (81 casillas + pasar) |
| Valor | 1 si el que juega acabó ganando, -1 si perdió |
| Propiedad | de quién acabó siendo cada casilla (ayuda a aprender, no se usa al jugar) |

El formato binario está documentado en `GeneradorPartidas.java` y lo lee `datos.py`.

### Los planos de entrada (`EntradaRed.java`)

Siempre desde el punto de vista del que juega: 0 piedras propias · 1 rivales · 2 vacías donde
no se puede jugar (suicidio o ko) · 3 propias en atari · 4 rivales en atari · 5 propias con dos
libertades · 6 rivales con dos libertades · 7 última jugada · 8 unos si juegan negras · 9 unos.

## 2. Entrenar

```bash
uv run python entrenar.py --datos datos/dificil --salida modelos/red.pt --epocas 6
```

- Red residual: 6 bloques de 64 canales, y tres cabezas: **política** (qué jugar), **valor**
  (quién gana) y **propiedad** (de quién será cada casilla; solo para entrenar).
- Aumento de datos: cada lote se gira o se refleja al azar (las 8 simetrías del tablero).
- El 5 % de los lotes (partidas enteras) se aparta para validar; se guarda el mejor modelo.
- `--temperatura 0.5` afila el objetivo de la política hacia la jugada más visitada.

## 3. Exportar a Java

```bash
uv run python exportar.py modelos/red.pt ../go-core/src/main/resources/ia/red9.bin
```

Suma las normalizaciones de lotes a las convoluciones y escribe los pesos en el formato que
lee `RedNeuronal.leer()` (documentado en `RedNeuronal.java`).

`crear_red_prueba.py` crea una red diminuta y sus salidas esperadas para el test de Java
(`RedNeuronalTest`), que comprueba que Java y PyTorch calculan exactamente lo mismo.

## 4. Mejorar con su propio juego

`bucle.sh vuelta lotes visitas` hace una vuelta como AlphaGo Zero: la red actual
(`modelos/actual.bin`) juega contra sí misma con PUCT, se reentrena con todo y un torneo dice si
la nueva es mejor (si gana más del 55 %, se copia a `actual.pt`/`actual.bin` a mano). Es lento en
CPU: cada vuelta lleva unas 4 horas.

```bash
cp modelos/red-6x64.pt modelos/actual.pt
uv run python exportar.py modelos/actual.pt modelos/actual.bin
./bucle.sh 1 50 200      # 50 lotes de 20 partidas, 200 visitas por jugada
```

| Vuelta | Partidas nuevas | Autojuego | Reentreno (3 épocas) | Nueva contra anterior (100 partidas, 500 ms) |
|---|---|---|---|---|
| 1 | 1000 (77 291 posiciones) | 3 h 17 min | 28 min | **91 de 100** |
| 2 | 1000 (78 631 posiciones) | 3 h 21 min | 31 min | **85 de 100** |

El acierto prediciendo la jugada de la búsqueda casi no cambia (en torno al 41-45 %); lo que mejora es
el juego: cada vuelta aprende de partidas más fuertes que las de Difícil.

### Por las noches: `bucle-noche.sh`

Encadena vueltas hasta una hora límite y se para solo; la noche siguiente sigue donde lo dejó
(cada fase de cada vuelta deja su fichero). Impide que el portátil se suspenda mientras trabaja y
usa su propia copia de `go-core/target/classes`, así que de día se puede recompilar sin problema.

```bash
cd ia-entrenamiento
nohup ./bucle-noche.sh 08:00 > /dev/null 2>&1 &     # hora límite, lotes (50), visitas (200)
```

- Si la red nueva gana más del 55 % a la actual, la sustituye (`modelos/actual.*`) y se mide
  contra Difícil (40 partidas, 1 s).
- Resumen: `modelos/registro.md`; detalle: `modelos/noche-AAAA-MM-DD.log`.
- Pararlo antes: `touch modelos/PARAR` (acaba la fase en curso) o `pkill -f bucle-noche`.
- **No toca el juego.** Por la mañana, si `modelos/actual.bin` es distinta de la del juego:

```bash
cmp modelos/actual.bin ../go-core/src/main/resources/ia/red9.bin || \
    cp modelos/actual.bin ../go-core/src/main/resources/ia/red9.bin
# después: ./mvnw verify, rehacer docs/torneo-ia.md (apartado 5) y commit
```

## 5. Medir: el torneo

```bash
java -cp go-core/target/classes es.uclm.go.common.ia.Torneo 40 1000 11 docs/torneo-ia.md \
     facil normal dificil experta
```

Todos contra todos, mitad de partidas con cada color, el mismo tiempo por jugada y un hilo por
IA. El Elo sale del modelo de Bradley-Terry con un intervalo del 95 % (bootstrap).

## La red incluida en el juego (`red9.bin`, 18/11/2026)

Es la red de la vuelta 2 del bucle. Su punto de partida, entrenado solo con partidas de Difícil:

| | |
|---|---|
| Datos | 6000 partidas de Difícil contra sí mismo (2500 simulaciones por jugada): 570 078 posiciones, 93 min con 11 hilos |
| Red | 6 bloques × 64 canales (1,8 MB) |
| Entrenamiento | 6 épocas, AdamW con ciclo de un solo pico (máx. 0,002), lotes de 256: 52 min en la CPU (12 hilos) |
| Validación (5 % de los lotes, partidas que no ha visto) | acierta la jugada más visitada el **44,6 %** de las veces; error cuadrático del valor 0,348 |
| Velocidad en Java | 2,8 ms por evaluación y por hilo (i5-1334U) |

La evolución por épocas (validación): acierto 31,3 % → 34,0 % → 40,0 % → 42,1 % → 44,4 % → 44,6 %; valor
0,451 → 0,387 → 0,382 → 0,360 → 0,350 → 0,348. Las cifras de entrenamiento y validación van parejas: no
memoriza las partidas.

Fuerza: ver [`docs/torneo-ia.md`](../docs/torneo-ia.md).
