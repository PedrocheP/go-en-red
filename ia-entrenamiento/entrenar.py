"""Entrena la red con los lotes de GeneradorPartidas.

  uv run python entrenar.py --datos datos/dificil --salida modelos/red.pt [--epocas 10] [--desde modelos/anterior.pt]

Separa el 5 % de los lotes (partidas enteras, no posiciones sueltas) para medir sin trampas.
En cada lote de entrenamiento aplica una de las 8 simetrías al azar.
Pérdida = entropía cruzada de la política + error cuadrático del valor + 0,5 · error de la propiedad.
Guarda el modelo que mejor lo hace con los datos separados.
"""
import argparse
import math
import random
import time
from pathlib import Path

import numpy as np
import torch
import torch.nn.functional as F

from datos import ficheros_de, leer_ficheros, simetria
from red import Red

PESO_PROPIEDAD = 0.5


def perdidas(red, e, p, v, d):
    logits, valor, propiedad = red(e)
    l_pol = -(p * F.log_softmax(logits, dim=1)).sum(1).mean()
    l_val = F.mse_loss(valor, v)
    l_prop = F.mse_loss(propiedad, d)
    acierto = (logits.argmax(1) == p.argmax(1)).float().mean()
    return l_pol, l_val, l_prop, acierto


def afilar(datos, temperatura):
    """Política ∝ visitas^(1/T) (las visitas ya vienen normalizadas: da igual)."""
    if temperatura == 1.0:
        return datos
    e, p, v, d = datos
    p = p.astype(np.float64) ** (1 / temperatura)
    p = (p / p.sum(1, keepdims=True)).astype(np.float32)
    return e, p, v, d


def evaluar(red, datos, lote=1024):
    red.eval()
    sumas = np.zeros(4)
    n = len(datos[0])
    with torch.no_grad():
        for i in range(0, n, lote):
            partes = [torch.from_numpy(x[i:i + lote]) for x in datos]
            partes[0] = partes[0].float()
            r = perdidas(red, *partes)
            sumas += np.array([x.item() for x in r]) * len(partes[0])
    return sumas / n


def main():
    a = argparse.ArgumentParser()
    a.add_argument("--datos", nargs="+", required=True)
    a.add_argument("--salida", required=True)
    a.add_argument("--desde")
    a.add_argument("--epocas", type=int, default=10)
    a.add_argument("--lote", type=int, default=256)
    a.add_argument("--lr", type=float, default=2e-3)
    a.add_argument("--bloques", type=int, default=6)
    a.add_argument("--canales", type=int, default=64)
    a.add_argument("--hilos", type=int, default=10)
    a.add_argument("--semilla", type=int, default=2026)
    a.add_argument("--temperatura", type=float, default=1.0,
                   help="objetivo de política ∝ visitas^(1/T): con T < 1 se afila hacia la más visitada")
    args = a.parse_args()
    torch.set_num_threads(args.hilos)
    torch.manual_seed(args.semilla)
    random.seed(args.semilla)

    ficheros = ficheros_de(args.datos)
    random.Random(args.semilla).shuffle(ficheros)
    corte = max(1, len(ficheros) // 20)
    validacion = afilar(leer_ficheros(ficheros[:corte]), args.temperatura)
    entreno = afilar(leer_ficheros(ficheros[corte:]), args.temperatura)
    n = len(entreno[0])
    print(f"{len(ficheros)} lotes: {n} posiciones para entrenar, {len(validacion[0])} para validar")

    if args.desde:
        guardado = torch.load(args.desde, map_location="cpu", weights_only=False)
        red = Red(**guardado["config"])
        red.load_state_dict(guardado["pesos"])
    else:
        red = Red(bloques=args.bloques, canales=args.canales)
    pasos = args.epocas * math.ceil(n / args.lote)
    opt = torch.optim.AdamW(red.parameters(), lr=args.lr, weight_decay=1e-4)
    plan = torch.optim.lr_scheduler.OneCycleLR(opt, max_lr=args.lr, total_steps=pasos, pct_start=0.1)
    tensores = [torch.from_numpy(x) for x in entreno]
    mejor = float("inf")
    Path(args.salida).parent.mkdir(parents=True, exist_ok=True)
    for epoca in range(1, args.epocas + 1):
        red.train()
        orden = torch.randperm(n)
        inicio = time.time()
        suma = np.zeros(4)
        for i in range(0, n, args.lote):
            idx = orden[i:i + args.lote]
            e, p, v, d = (x[idx] for x in tensores)
            e, p, d = simetria(e.float(), p, d, random.randrange(8))
            r = perdidas(red, e, p, v, d)
            total = r[0] + r[1] + PESO_PROPIEDAD * r[2]
            opt.zero_grad()
            total.backward()
            opt.step()
            plan.step()
            suma += np.array([x.item() for x in r]) * len(idx)
        t = suma / n
        val = evaluar(red, validacion)
        combinada = val[0] + val[1]
        print(f"Época {epoca}: entreno política {t[0]:.3f} valor {t[1]:.3f} propiedad {t[2]:.3f} acierto {t[3]:.1%}"
              f" | validación política {val[0]:.3f} valor {val[1]:.3f} propiedad {val[2]:.3f} acierto {val[3]:.1%}"
              f" ({time.time() - inicio:.0f} s)", flush=True)
        if combinada < mejor:
            mejor = combinada
            torch.save({"config": red.config, "pesos": red.state_dict()}, args.salida)
    print("Mejor validación (política + valor):", round(mejor, 4), "→", args.salida)


if __name__ == "__main__":
    main()
