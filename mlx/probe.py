"""Kurze Leistungsprobe: Wie schnell trainiert der M4 Pro Netze in Gaertner-, Mittel- und Fliegengroesse?"""
import time, mlx.core as mx, mlx.nn as nn, mlx.optimizers as optim

class Netz(nn.Module):
    def __init__(s, ein, breit, tief, aus):
        super().__init__()
        dims = [ein] + [breit] * tief
        s.schichten = [nn.Linear(a, b) for a, b in zip(dims[:-1], dims[1:])]
        s.kopf = nn.Linear(breit, aus)
    def __call__(s, x):
        for l in s.schichten: x = nn.gelu(l(x))
        return s.kopf(x)

def probe(name, breit, tief, batch=256, schritte=30):
    mx.random.seed(0)
    m = Netz(512, breit, tief, 16); mx.eval(m.parameters())
    n = sum(v.size for _, v in nn.utils.tree_flatten(m.parameters()))
    opt = optim.Adam(learning_rate=1e-4)
    def verlust(m, x, y): return nn.losses.mse_loss(m(x), y)
    schritt = nn.value_and_grad(m, verlust)
    x = mx.random.normal((batch, 512)); y = mx.random.normal((batch, 16))
    for i in range(schritte + 5):
        if i == 5: t0 = time.perf_counter()
        l, g = schritt(m, x, y); opt.update(m, g); mx.eval(m.parameters(), opt.state, l)
    dt = (time.perf_counter() - t0) / schritte
    spitze = mx.get_peak_memory() / 1e9 if hasattr(mx, "get_peak_memory") else float("nan")
    print(f"{name:12s} {n/1e6:8.2f} Mio. Gewichte | {dt*1000:8.1f} ms je Lernschritt (Batch {batch}) | {batch/dt:10.0f} Erfahrungen/s | Spitzenspeicher {spitze:.2f} GB")

print("Leistungsprobe MLX (GPU)")
probe("Gaertner", 128, 2)
probe("Mittel", 1024, 4)
probe("Fliege", 2048, 6)
probe("Gross", 4096, 6, schritte=10)
