"""Re-render a raster foreground's style onto a new glyph.

Model, in premultiplied RGBA:
- Inside the glyph the colour depends only on the position along one direction: a dense profile sampled from the
  original, which also holds multi-stop gradients such as the rainbow.
- Optional echoes: hard copies of the glyph stacked behind it at multiples of one offset (the Leap variants).
- Behind those lie shadow layers: shifted, blurred copies of the glyph, either in one colour ("solid") or in the glyph's
  own colours ("glow"). Layers are chosen greedily; for each blur the best shift comes from an FFT cross-correlation.
Fitting on the original glyph and comparing the reconstruction with the original shows how well the model holds before
it is applied to the new glyph.
"""

import numpy as np

SIGMAS = (0.6, 1.2, 2.5, 4, 6, 9, 13, 18, 25)
MAX_SHIFT = 28
PAD = 64


def blur(img, sigma):
    if sigma <= 0:
        return img
    h, w = img.shape[:2]
    pad = int(4 * sigma) + 2
    padded = np.pad(img, [(pad, pad), (pad, pad)] + [(0, 0)] * (img.ndim - 2))
    ky = np.fft.fftfreq(padded.shape[0])[:, None]
    kx = np.fft.rfftfreq(padded.shape[1])[None, :]
    kernel = np.exp(-2 * (np.pi * sigma) ** 2 * (kx**2 + ky**2))
    if img.ndim == 3:
        kernel = kernel[..., None]
    out = np.fft.irfft2(np.fft.rfft2(padded, axes=(0, 1)) * kernel, s=padded.shape[:2], axes=(0, 1))
    return out[pad : pad + h, pad : pad + w]


def shift(img, dx, dy):
    return np.roll(np.roll(img, dy, axis=0), dx, axis=1)


def subshift(img, dx, dy):
    """Shift by a fractional number of pixels (Fourier phase ramp), clipped to the valid range."""
    ky = np.fft.fftfreq(img.shape[0])[:, None]
    kx = np.fft.rfftfreq(img.shape[1])[None, :]
    ramp = np.exp(-2j * np.pi * (kx * dx + ky * dy))
    return np.clip(np.fft.irfft2(np.fft.rfft2(img) * ramp, s=img.shape), 0, 1)


def premultiply(rgba):
    return np.concatenate([rgba[..., :3] * rgba[..., 3:], rgba[..., 3:]], axis=-1)


def unpremultiply(p):
    a = np.clip(p[..., 3:], 0, 1)
    rgb = np.where(a > 1e-6, p[..., :3] / np.maximum(a, 1e-6), 0)
    return np.concatenate([np.clip(rgb, 0, 1), a], axis=-1)


def _xcorr(t, b):
    """Return C[s] = sum_x t(x) b(x - s) for shifts |s| <= MAX_SHIFT, indexed [dy + MAX_SHIFT, dx + MAX_SHIFT]."""
    shape = (t.shape[0] + PAD, t.shape[1] + PAD)
    c = np.fft.irfft2(np.fft.rfft2(t, shape) * np.conj(np.fft.rfft2(b, shape)), shape)
    # c[k] = sum_x t(x + k) b(x) = sum_x t(x) b(x - k).
    idx = np.arange(-MAX_SHIFT, MAX_SHIFT + 1) % shape[0]
    jdx = np.arange(-MAX_SHIFT, MAX_SHIFT + 1) % shape[1]
    return c[np.ix_(idx, jdx)]


class Style:
    def __init__(self, image, old_mask, max_layers=4, echoes=0, exclude=None):
        self.p = premultiply(image)
        self.mask = old_mask
        self.exclude = exclude
        self.echo = None
        self._fit_fill()
        if echoes:
            self._fit_echoes(echoes)
        self._fit_layers(max_layers)

    # Echoes: hard copies stacked behind the glyph at k times one offset, nearest in front ----------------------------
    def _echo_stack(self, mask, step=None, alphas=None, colours=None):
        ex, ey = step if step is not None else self.echo[0]
        alphas = alphas if alphas is not None else self.echo[1]
        rgb = np.zeros(mask.shape + (3,))
        clear = np.ones(mask.shape)  # transparency of the echoes in front
        weights = []
        for k, a in enumerate(alphas, start=1):
            e = a * subshift(mask, k * ex, k * ey)
            weights.append(clear * e)
            clear = clear * (1 - e)
        if colours is not None:
            rgb = sum(w[..., None] * c for w, c in zip(weights, colours))
        return weights, rgb, 1 - clear

    def _fit_echoes(self, n):
        m = self.mask
        ys, xs = np.nonzero(m > 0.01)
        crop = np.s_[max(ys.min() - 48, 0) : ys.max() + 48, max(xs.min() - 48, 0) : xs.max() + 48]
        mc, target_a = m[crop], self.p[..., 3][crop]

        def fit_alphas(step, alphas):
            shifted = [subshift(m, k * step[0], k * step[1])[crop] for k in range(1, n + 1)]

            def error(al):
                clear = np.ones(mc.shape)
                for a, e in zip(al, shifted):
                    clear = clear * (1 - a * e)
                return ((target_a - (mc + (1 - mc) * (1 - clear))) ** 2).sum()

            alphas = list(alphas)
            for grid in (np.linspace(0, 1, 21), np.linspace(-0.05, 0.05, 11)):
                for _ in range(2):
                    for k in range(n):
                        options = np.clip(grid if grid[0] >= 0 else alphas[k] + grid, 0, 1)
                        alphas[k] = min(options, key=lambda v: error(alphas[:k] + [v] + alphas[k + 1 :]))
            return alphas, error(alphas)

        best = None
        for ey in np.arange(4, 12.01, 0.5):
            for ex in (-1, 0, 1):
                alphas, err = fit_alphas((ex, ey), [0.3] * n)
                if best is None or err < best[0]:
                    best = (err, (ex, ey), alphas)
        coarse = best[1]
        for dx in np.arange(-0.5, 0.51, 0.25):
            for dy in np.arange(-0.4, 0.41, 0.1):
                alphas, err = fit_alphas((coarse[0] + dx, coarse[1] + dy), best[2])
                if err < best[0]:
                    best = (err, (coarse[0] + dx, coarse[1] + dy), alphas)
        _, step, alphas = best
        weights, _, _ = self._echo_stack(m, step, alphas)
        # Colours: with the stack fixed, the premultiplied colour is linear in each echo's colour.
        target = self.p[..., :3] - m[..., None] * self.fill(m)[..., :3]
        basis = np.stack([((1 - m) * w).ravel() for w in weights], 1)
        colours = np.clip(np.linalg.lstsq(basis, target.reshape(-1, 3), rcond=None)[0], 0, 1)
        self.echo = (step, alphas, list(colours))

    # Fill ---------------------------------------------------------------------------------------------------------
    def _coord(self, shape, angle):
        h, w = shape
        yy, xx = np.mgrid[0:h, 0:w]
        return xx * np.cos(np.radians(angle)) + yy * np.sin(np.radians(angle))

    def _profile(self, angle, core):
        t = np.rint(self._coord(self.mask.shape, angle)[core]).astype(int)
        lo = t.min()
        counts = np.bincount(t - lo)
        sums = np.stack([np.bincount(t - lo, weights=self.p[..., c][core]) for c in range(4)], -1)
        means = sums / np.maximum(counts, 1)[:, None]
        err = ((self.p[core] - means[t - lo]) ** 2).sum()
        return err, lo, counts, means

    def _fit_fill(self):
        core = self.mask > 0.999
        # Stay off the anti-aliased rim so edge pixels don't pull the profile toward the background.
        for _ in range(2):
            core &= np.roll(core, 1, 0) & np.roll(core, -1, 0) & np.roll(core, 1, 1) & np.roll(core, -1, 1)
        coarse = min(range(0, 180, 4), key=lambda a: self._profile(a, core)[0])
        self.angle = min(np.arange(coarse - 4, coarse + 4.01, 0.5), key=lambda a: self._profile(a, core)[0])
        _, lo, counts, means = self._profile(self.angle, core)
        idx = np.arange(len(counts))
        filled = counts > 0
        means = np.stack([np.interp(idx, idx[filled], means[filled, c]) for c in range(4)], -1)
        # Light smoothing: sparse bins at the ends of the range are noisy.
        k = np.exp(-0.5 * (np.arange(-4, 5) / 1.5) ** 2)
        k /= k.sum()
        padded = np.pad(means, ((4, 4), (0, 0)), mode="edge")
        self.profile = np.stack([np.convolve(padded[:, c], k, mode="valid") for c in range(4)], -1)
        self.profile_lo = lo
        self.fill_residual = np.sqrt(((self.p[core] - self.fill(self.mask)[core]) ** 2).mean())

    def fill(self, mask):
        t = np.rint(self._coord(mask.shape, self.angle)).astype(int) - self.profile_lo
        return self.profile[np.clip(t, 0, len(self.profile) - 1)]

    # Shadow layers ------------------------------------------------------------------------------------------------
    def _basis(self, mask, kind, sigma):
        if kind == "solid":
            return blur(mask, sigma)[..., None] * np.ones(4)
        return blur(self.fill(mask) * mask[..., None], sigma)

    def _fit_layers(self, max_layers):
        m = self.mask
        region = (m < 0.98).astype(float)
        if self.exclude is not None:
            region *= ~self.exclude
        vis = (1 - m) * self._behind(m) * region  # a layer is seen through the glyph and the echoes
        self.layers = []
        residual = (self.p - self._compose(m)) * region[..., None]
        self.layer_log = [(residual**2).sum()]
        for _ in range(max_layers):
            best = None
            for kind in ("solid", "glow"):
                for sigma in SIGMAS:
                    b = self._basis(m, kind, sigma)
                    den = [_xcorr(vis**2, b[..., c] ** 2) for c in range(4)]
                    num = [_xcorr(residual[..., c] * vis, b[..., c]) for c in range(4)]
                    if kind == "solid":
                        # Per channel: premultiplied colour and opacity are free coefficients.
                        gain = sum(n**2 / np.maximum(d, 1e-9) for n, d in zip(num, den))
                    else:
                        gain = sum(num) ** 2 / np.maximum(sum(den), 1e-9)
                    j = np.unravel_index(np.argmax(gain), gain.shape)
                    if best is None or gain[j] > best[0]:
                        if kind == "solid":
                            coef = [n[j] / max(d[j], 1e-9) for n, d in zip(num, den)]
                        else:
                            coef = [sum(n[j] for n in num) / max(sum(d[j] for d in den), 1e-9)] * 4
                        best = (gain[j], kind, sigma, j[1] - MAX_SHIFT, j[0] - MAX_SHIFT, coef)
            _, kind, sigma, dx, dy, coef = best
            coef = np.array(coef)
            if kind == "solid":
                coef[3] = max(coef[3], 0)
                coef[:3] = np.clip(coef[:3], 0, coef[3])
            else:
                coef = np.clip(coef, 0, None)
            self.layers.append((kind, sigma, dx, dy, coef))
            candidate = (self.p - self._compose(m)) * region[..., None]
            err = (candidate**2).sum()
            if err > 0.97 * self.layer_log[-1]:
                self.layers.pop()
                break
            residual = candidate
            self.layer_log.append(err)

    def _shadow(self, mask):
        total = np.zeros(mask.shape + (4,))
        for kind, sigma, dx, dy, coef in self.layers:
            total += shift(self._basis(mask, kind, sigma), dx, dy) * coef
        return total

    def _behind(self, mask):
        return np.ones(mask.shape) if self.echo is None else 1 - self._echo_stack(mask)[2]

    def _compose(self, mask):
        m = mask[..., None]
        back = self._behind(mask)[..., None] * self._shadow(mask)
        if self.echo is not None:
            _, rgb, a = self._echo_stack(mask, colours=self.echo[2])
            back = back + np.concatenate([rgb, a[..., None]], -1)
        return m * self.fill(mask) + (1 - m) * back

    def render(self, mask):
        return unpremultiply(self._compose(mask))

    def describe(self):
        parts = [f"fill along {self.angle:g} degrees (rms {self.fill_residual:.3f})"]
        if self.echo is not None:
            (ex, ey), alphas, colours = self.echo
            rgbs = " ".join(str(tuple(int(round(255 * v)) for v in c)) for c in colours)
            parts.append(f"echoes step ({ex:g},{ey:g}) alphas {[round(float(a), 2) for a in alphas]} rgb {rgbs}")
        for kind, sigma, dx, dy, coef in self.layers:
            if kind == "solid":
                a = coef[3]
                rgb = tuple(int(round(255 * v / a)) if a > 0 else 0 for v in coef[:3])
                parts.append(f"solid rgb{rgb} opacity {a:.2f} blur {sigma} shift ({dx},{dy})")
            else:
                parts.append(f"glow {coef[0]:.2f} blur {sigma} shift ({dx},{dy})")
        return "; ".join(parts)
