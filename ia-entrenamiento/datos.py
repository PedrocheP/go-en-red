"""Lectura de los lotes que escribe GeneradorPartidas (Java) y aumento de datos con simetrías.

Formato de cada fichero (big-endian), ver GeneradorPartidas.java:
  cabecera:  "GODATOS1", int planos, int tamaño
  cada posición (n = tamaño * tamaño):
    planos * n bits empaquetados (el primero en el bit más alto)
    (n + 1) unsigned short: visitas de cada casilla y de pasar
    byte con signo: resultado para el que juega (1, -1 o 0)
    n bytes con signo: dueño final de cada casilla para el que juega
"""
from pathlib import Path

import numpy as np

MAGICO = b"GODATOS1"


def leer_lote(fichero: Path):
    """Devuelve (entradas uint8 [N, planos, t, t], politica float32 [N, n+1], valor float32 [N], dueno float32 [N, n])."""
    datos = fichero.read_bytes()
    if datos[:8] != MAGICO:
        raise ValueError(f"{fichero} no es un lote de partidas")
    planos, tamano = np.frombuffer(datos[8:16], dtype=">i4")
    n = int(tamano) * int(tamano)
    bytes_planos = (int(planos) * n + 7) // 8
    tipo = np.dtype([
        ("planos", np.uint8, (bytes_planos,)),
        ("visitas", ">u2", (n + 1,)),
        ("valor", np.int8),
        ("dueno", np.int8, (n,)),
    ])
    registros = np.frombuffer(datos[16:], dtype=tipo)
    bits = np.unpackbits(registros["planos"], axis=1)[:, : int(planos) * n]
    entradas = bits.reshape(-1, int(planos), int(tamano), int(tamano))
    visitas = registros["visitas"].astype(np.float32)
    suma = visitas.sum(axis=1, keepdims=True)
    politica = visitas / np.maximum(suma, 1)
    return entradas, politica, registros["valor"].astype(np.float32), registros["dueno"].astype(np.float32)


def ficheros_de(carpetas):
    """Todos los lotes de esas carpetas, en orden."""
    return [f for c in carpetas for f in sorted(Path(c).glob("lote-*.bin"))]


def leer_ficheros(ficheros):
    """Junta varios lotes en cuatro arrays (como leer_lote)."""
    if not ficheros:
        raise SystemExit("No hay lotes que leer")
    partes = [leer_lote(f) for f in ficheros]
    return tuple(np.concatenate([parte[k] for parte in partes]) for k in range(4))


def simetria(entradas, politica, dueno, k: int):
    """Aplica una de las 8 simetrías del tablero (k de 0 a 7) a un lote entero (arrays de PyTorch o NumPy).

    entradas [B, planos, t, t]; politica [B, n+1] (pasar no se mueve); dueno [B, n].
    """
    import torch

    t = entradas.shape[-1]

    def transformar(x):   # x [..., t, t]
        if k >= 4:
            x = torch.flip(x, dims=[-1])
        return torch.rot90(x, k % 4, dims=[-2, -1])

    b = entradas.shape[0]
    tablero = politica[:, :-1].reshape(b, t, t)
    politica = torch.cat([transformar(tablero).reshape(b, -1), politica[:, -1:]], dim=1)
    dueno = transformar(dueno.reshape(b, t, t)).reshape(b, -1)
    return transformar(entradas), politica, dueno
