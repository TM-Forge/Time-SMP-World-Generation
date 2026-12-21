package studio.timeandtime.worldgen.kernel;

/**
 * Octave gradient noise owned by twg (mirrors Noise in tools/speceval.py).
 *
 * <p>Not a wrapper around Minecraft's NormalNoise: the hash, gradients, fade
 * and amplitude normalisation are implemented here and frozen forever for a
 * released spec bundle.
 */
public final class NoiseSampler {
    private final long seed;
    private final int firstOctave;
    private final double[] amplitudes;
    private final double ampSum;

    public NoiseSampler(long seed, int firstOctave, double[] amplitudes) {
        this.seed = seed;
        this.firstOctave = firstOctave;
        this.amplitudes = amplitudes.clone();
        double sum = 0.0;
        for (double a : this.amplitudes) {
            sum += Math.abs(a);
        }
        this.ampSum = sum != 0.0 ? sum : 1.0;
    }

    private long hash(long ix, long iy, long iz) {
        long h = seed;
        h ^= ix * 0x9E3779B97F4A7C15L;
        h ^= iy * 0xC2B2AE3D27D4EB4FL;
        h ^= iz * 0x165667B19E3779F9L;
        return KernelMath.splitmix64(h);
    }

    private double grad2(long ix, long iz, double dx, double dz) {
        double[] g = KernelMath.GRAD2[(int) (hash(ix, 0L, iz) & 7L)];
        return g[0] * dx + g[1] * dz;
    }

    private double perlin2(double x, double z) {
        long x0 = (long) Math.floor(x);
        long z0 = (long) Math.floor(z);
        double xf = x - (double) x0;
        double zf = z - (double) z0;
        double u = KernelMath.fade(xf);
        double w = KernelMath.fade(zf);

        double n00 = grad2(x0, z0, xf, zf);
        double n10 = grad2(x0 + 1L, z0, xf - 1.0, zf);
        double n01 = grad2(x0, z0 + 1L, xf, zf - 1.0);
        double n11 = grad2(x0 + 1L, z0 + 1L, xf - 1.0, zf - 1.0);
        return KernelMath.lerp(w, KernelMath.lerp(u, n00, n10), KernelMath.lerp(u, n01, n11));
    }

    private double grad3(long ix, long iy, long iz, double dx, double dy, double dz) {
        int[] g = KernelMath.GRAD3[(int) (hash(ix, iy, iz) & 15L)];
        return g[0] * dx + g[1] * dy + g[2] * dz;
    }

    private double perlin3(double x, double y, double z) {
        long x0 = (long) Math.floor(x);
        long y0 = (long) Math.floor(y);
        long z0 = (long) Math.floor(z);
        double xf = x - (double) x0;
        double yf = y - (double) y0;
        double zf = z - (double) z0;
        double u = KernelMath.fade(xf);
        double v = KernelMath.fade(yf);
        double w = KernelMath.fade(zf);

        double n000 = grad3(x0, y0, z0, xf, yf, zf);
        double n100 = grad3(x0 + 1L, y0, z0, xf - 1.0, yf, zf);
        double n010 = grad3(x0, y0 + 1L, z0, xf, yf - 1.0, zf);
        double n110 = grad3(x0 + 1L, y0 + 1L, z0, xf - 1.0, yf - 1.0, zf);
        double n001 = grad3(x0, y0, z0 + 1L, xf, yf, zf - 1.0);
        double n101 = grad3(x0 + 1L, y0, z0 + 1L, xf - 1.0, yf, zf - 1.0);
        double n011 = grad3(x0, y0 + 1L, z0 + 1L, xf, yf - 1.0, zf - 1.0);
        double n111 = grad3(x0 + 1L, y0 + 1L, z0 + 1L, xf - 1.0, yf - 1.0, zf - 1.0);

        double nx00 = KernelMath.lerp(u, n000, n100);
        double nx10 = KernelMath.lerp(u, n010, n110);
        double nx01 = KernelMath.lerp(u, n001, n101);
        double nx11 = KernelMath.lerp(u, n011, n111);
        double nxy0 = KernelMath.lerp(v, nx00, nx10);
        double nxy1 = KernelMath.lerp(v, nx01, nx11);
        return KernelMath.lerp(w, nxy0, nxy1);
    }

    public double sample2(double x, double z) {
        double total = 0.0;
        for (int i = 0; i < amplitudes.length; i++) {
            double amp = amplitudes[i];
            if (amp == 0.0) {
                continue;
            }
            double freq = Math.pow(2.0, (double) (firstOctave + i));
            total += amp * perlin2(x * freq, z * freq);
        }
        return total / ampSum;
    }

    public double sample3(double x, double y, double z) {
        double total = 0.0;
        for (int i = 0; i < amplitudes.length; i++) {
            double amp = amplitudes[i];
            if (amp == 0.0) {
                continue;
            }
            double freq = Math.pow(2.0, (double) (firstOctave + i));
            total += amp * perlin3(x * freq, y * freq, z * freq);
        }
        return total / ampSum;
    }
}
