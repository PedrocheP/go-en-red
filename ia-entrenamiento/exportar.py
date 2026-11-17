"""Exporta una red entrenada (.pt) al formato propio que lee RedNeuronal.java.

  uv run python exportar.py modelos/red.pt ../go-core/src/main/resources/ia/red9.bin

Las normalizaciones de lotes se suman a las convoluciones (w * g/sqrt(var+eps), b = beta - media * g/sqrt(var+eps)).
Formato: ver RedNeuronal.java.
"""
import struct
import sys

import numpy as np
import torch

from red import Red

MAGICO = b"GORED001"


def plegar(conv, bn):
    """Convolución sin sesgo + BatchNorm → (pesos, sesgo) equivalentes."""
    escala = bn.weight.detach() / torch.sqrt(bn.running_var + bn.eps)
    w = conv.weight.detach() * escala[:, None, None, None]
    b = bn.bias.detach() - bn.running_mean * escala
    return w, b


def escribir(salida, tensor):
    salida.write(np.ascontiguousarray(tensor.detach().cpu().numpy(), dtype=">f4").tobytes())


def conv3x3(salida, w, b):
    escribir(salida, w.permute(2, 3, 1, 0))   # [ky][kx][ci][co]
    escribir(salida, b)


def exportar(red: Red, destino):
    red.eval()
    c = red.config
    with open(destino, "wb") as salida:
        salida.write(MAGICO)
        salida.write(struct.pack(">5i", c["planos"], c["tamano"], c["bloques"], c["canales"], c["ocultas"]))
        conv3x3(salida, *plegar(red.entrada, red.bn_entrada))
        for b in red.bloques:
            conv3x3(salida, *plegar(b.conv1, b.bn1))
            conv3x3(salida, *plegar(b.conv2, b.bn2))
        w, b = plegar(red.pol_conv, red.pol_bn)
        escribir(salida, w[:, :, 0, 0].T)   # [ci][co]
        escribir(salida, b)
        escribir(salida, red.pol_lineal.weight)
        escribir(salida, red.pol_lineal.bias)
        w, b = plegar(red.val_conv, red.val_bn)
        escribir(salida, w[:, :, 0, 0].T)
        escribir(salida, b)
        escribir(salida, red.val_oculta.weight)
        escribir(salida, red.val_oculta.bias)
        escribir(salida, red.val_salida.weight)
        escribir(salida, red.val_salida.bias)


def cargar(fichero) -> Red:
    guardado = torch.load(fichero, map_location="cpu", weights_only=False)
    red = Red(**guardado["config"])
    red.load_state_dict(guardado["pesos"])
    return red


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("Uso: exportar.py modelo.pt destino.bin")
    exportar(cargar(sys.argv[1]), sys.argv[2])
    print("Exportada a", sys.argv[2])
