"""La red residual (la misma estructura que RedNeuronal.java, más una cabeza de propiedad que solo ayuda a entrenar)."""
import torch
from torch import nn


class Bloque(nn.Module):
    def __init__(self, canales):
        super().__init__()
        self.conv1 = nn.Conv2d(canales, canales, 3, padding=1, bias=False)
        self.bn1 = nn.BatchNorm2d(canales)
        self.conv2 = nn.Conv2d(canales, canales, 3, padding=1, bias=False)
        self.bn2 = nn.BatchNorm2d(canales)

    def forward(self, x):
        y = torch.relu(self.bn1(self.conv1(x)))
        y = self.bn2(self.conv2(y))
        return torch.relu(x + y)


class Red(nn.Module):
    def __init__(self, planos=10, tamano=9, bloques=6, canales=64, ocultas=64):
        super().__init__()
        n = tamano * tamano
        self.config = dict(planos=planos, tamano=tamano, bloques=bloques, canales=canales, ocultas=ocultas)
        self.entrada = nn.Conv2d(planos, canales, 3, padding=1, bias=False)
        self.bn_entrada = nn.BatchNorm2d(canales)
        self.bloques = nn.ModuleList(Bloque(canales) for _ in range(bloques))
        # Política
        self.pol_conv = nn.Conv2d(canales, 2, 1, bias=False)
        self.pol_bn = nn.BatchNorm2d(2)
        self.pol_lineal = nn.Linear(2 * n, n + 1)
        # Valor
        self.val_conv = nn.Conv2d(canales, 1, 1, bias=False)
        self.val_bn = nn.BatchNorm2d(1)
        self.val_oculta = nn.Linear(n, ocultas)
        self.val_salida = nn.Linear(ocultas, 1)
        # Propiedad (solo entrenamiento: de quién acaba cada casilla)
        self.prop_conv = nn.Conv2d(canales, 1, 1)

    def forward(self, x):
        x = torch.relu(self.bn_entrada(self.entrada(x)))
        for b in self.bloques:
            x = b(x)
        p = torch.relu(self.pol_bn(self.pol_conv(x))).flatten(1)
        politica = self.pol_lineal(p)
        v = torch.relu(self.val_bn(self.val_conv(x))).flatten(1)
        valor = torch.tanh(self.val_salida(torch.relu(self.val_oculta(v)))).squeeze(1)
        propiedad = torch.tanh(self.prop_conv(x)).flatten(1)
        return politica, valor, propiedad
