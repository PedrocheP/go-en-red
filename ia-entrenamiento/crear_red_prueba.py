"""Crea la red diminuta (y al azar) con la que el test de Java comprueba que RedNeuronal calcula
exactamente lo mismo que PyTorch. Escribe:

  ../go-core/src/test/resources/ia/red-prueba.bin        (la red, en el formato de exportar.py)
  ../go-core/src/test/resources/ia/red-prueba-esperado.txt (por cada entrada: el valor y los 82 logits)

Entradas de prueba (las mismas que genera el test): entrada[i] = 1 si (i * (k + 3) + k) % 5 < 2, si no 0,
con k = 0, 1, 2.
"""
from pathlib import Path

import torch

from exportar import exportar
from red import Red

DESTINO = Path(__file__).parent.parent / "go-core/src/test/resources/ia"


def entrada(k, planos=10, n=81):
    return torch.tensor([1.0 if (i * (k + 3) + k) % 5 < 2 else 0.0 for i in range(planos * n)]).reshape(1, planos, 9, 9)


def main():
    torch.manual_seed(7)
    red = Red(bloques=2, canales=8, ocultas=16)
    # Estadísticas de BatchNorm distintas de las iniciales, para probar también el plegado
    with torch.no_grad():
        for m in red.modules():
            if isinstance(m, torch.nn.BatchNorm2d):
                m.running_mean.uniform_(-0.5, 0.5)
                m.running_var.uniform_(0.5, 2.0)
                m.weight.uniform_(0.5, 1.5)
                m.bias.uniform_(-0.3, 0.3)
    red.eval()
    DESTINO.mkdir(parents=True, exist_ok=True)
    exportar(red, DESTINO / "red-prueba.bin")
    with open(DESTINO / "red-prueba-esperado.txt", "w") as salida, torch.no_grad():
        for k in range(3):
            logits, valor, _ = red(entrada(k))
            salida.write(f"{valor.item():.7f} " + " ".join(f"{x:.7f}" for x in logits[0].tolist()) + "\n")
    print("Escrita la red de prueba en", DESTINO)


if __name__ == "__main__":
    main()
