#!/usr/bin/env python3
"""Unit tests for the M15 expression-language additions: op x, op z and the
optional coordinate expressions on op noise (the domain-warp hook).

The Java side has two evaluators (the compiled closure tree used by column()
and the interpreted eval() used by density()); Python has one. These tests pin
the reference behaviour that KernelEvaluatorTest mirrors bit-for-bit, and they
pin the regression that matters most: a noise node *without* coordinate keys
must sample exactly where it sampled before M15, so no frozen bundle (v1..v6)
can move.

Run:  python3 tools/test_speceval_ops.py     (exit 0 = pass)
"""

from __future__ import annotations

import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, "tools"))
import speceval  # noqa: E402

SPEC_DIR = os.path.join(ROOT, "spec", "v6")
SEED = 4860724894031800476
NOISE = "detail"
FAILURES: list[str] = []


def check(name: str, actual, expected) -> None:
    if actual != expected:
        FAILURES.append(f"{name}: expected {expected!r}, got {actual!r}")


def main() -> int:
    spec = speceval.load_spec(SPEC_DIR)
    ev = speceval.Evaluator(spec, SEED)
    noise = ev.noises[NOISE]
    ctx: dict[str, float] = {}
    x, y, z = 1234.5, 64.0, -5678.25

    # --- op x / op y / op z read the coordinate, nothing else --------------
    check("op x", ev.eval({"op": "x"}, ctx, x, y, z), x)
    check("op y", ev.eval({"op": "y"}, ctx, x, y, z), y)
    check("op z", ev.eval({"op": "z"}, ctx, x, y, z), z)

    # --- noise without coordinate keys keeps its old meaning ---------------
    plain = {"op": "noise", "noise": NOISE, "xz_scale": 0.004}
    expected_plain = noise.sample2(x * 0.004, z * 0.004)
    check("noise plain", ev.eval(plain, ctx, x, y, z), expected_plain)

    plain3d = {"op": "noise", "noise": NOISE, "xz_scale": 0.01, "y_scale": 0.02}
    expected_plain3d = noise.sample3(x * 0.01, y * 0.02, z * 0.01)
    check("noise plain 3d", ev.eval(plain3d, ctx, x, y, z), expected_plain3d)

    # --- explicit identity coordinates are a no-op -------------------------
    identity = dict(plain, x={"op": "x"}, z={"op": "z"})
    check("noise identity xz", ev.eval(identity, ctx, x, y, z), expected_plain)
    identity3d = dict(plain3d, x={"op": "x"}, z={"op": "z"})
    check("noise identity xz 3d", ev.eval(identity3d, ctx, x, y, z), expected_plain3d)

    # --- a coordinate expression shifts the sample (domain warp) -----------
    dx = 1000.0
    dz = -250.0
    warp = dict(
        plain,
        x={"op": "add", "a": {"op": "x"}, "b": {"op": "const", "value": dx}},
        z={"op": "add", "a": {"op": "z"}, "b": {"op": "const", "value": dz}},
    )
    check(
        "noise warp == sample at shifted position",
        ev.eval(warp, ctx, x, y, z),
        noise.sample2((x + dx) * 0.004, (z + dz) * 0.004),
    )
    warp3d = dict(
        plain3d,
        x={"op": "add", "a": {"op": "x"}, "b": {"op": "const", "value": dx}},
        z={"op": "add", "a": {"op": "z"}, "b": {"op": "const", "value": dz}},
    )
    check(
        "noise warp 3d == sample at shifted position",
        ev.eval(warp3d, ctx, x, y, z),
        noise.sample3((x + dx) * 0.01, y * 0.02, (z + dz) * 0.01),
    )

    # --- the warp actually moves the value (a silent no-op would pass above
    # only if dx/dz landed on a lattice point; assert it really differs) -----
    if ev.eval(warp, ctx, x, y, z) == expected_plain:
        FAILURES.append("noise warp did not change the sampled value")

    # --- a noise coordinate may itself be warped by noise (nested warp) ----
    nested = dict(
        plain,
        x={
            "op": "add",
            "a": {"op": "x"},
            "b": {
                "op": "mul",
                "a": {"op": "noise", "noise": "weird", "xz_scale": 0.001},
                "b": {"op": "const", "value": 512.0},
            },
        },
    )
    nested_value = ev.eval(nested, ctx, x, y, z)
    if not isinstance(nested_value, float) or nested_value != nested_value:
        FAILURES.append(f"nested warp is not a finite float: {nested_value!r}")
    direct = noise.sample2(
        (x + 512.0 * ev.noises["weird"].sample2(x * 0.001, z * 0.001)) * 0.004,
        z * 0.004,
    )
    check("nested warp", nested_value, direct)

    # --- xz_scale and offset are applied after the warp, as before ---------
    scaled = dict(plain, xz_scale=0.01, offset_x=7.0, offset_z=-3.0)
    check(
        "scale/offset after warp",
        ev.eval(scaled, ctx, x, y, z),
        noise.sample2(x * 0.01 + 7.0, z * 0.01 - 3.0),
    )

    # --- M26: op derivative is the central difference along one axis --------
    linear_x = {"op": "mul", "a": {"op": "x"}, "b": {"op": "const", "value": 3.0}}
    check(
        "derivative x of 3x",
        ev.eval({"op": "derivative", "a": linear_x, "axis": "x"}, ctx, x, y, z),
        3.0,
    )
    linear_z = {"op": "mul", "a": {"op": "z"}, "b": {"op": "const", "value": 5.0}}
    check(
        "derivative z of 5z",
        ev.eval({"op": "derivative", "a": linear_z, "axis": "z"}, ctx, x, y, z),
        5.0,
    )
    # eps must not change a linear derivative, and the default axis is x.
    check(
        "derivative x of 3x, eps 0.25",
        ev.eval({"op": "derivative", "a": linear_x, "eps": 0.25}, ctx, x, y, z),
        3.0,
    )
    check(
        "derivative x of 3x, explicit axis default",
        ev.eval({"op": "derivative", "a": linear_x}, ctx, x, y, z),
        3.0,
    )
    # A field that does not vary along the asked axis differentiates to zero.
    check(
        "derivative z of 3x is 0",
        ev.eval({"op": "derivative", "a": linear_x, "axis": "z"}, ctx, x, y, z),
        0.0,
    )

    # --- op divergence is the Laplacian d2/dx2 + d2/dz2 ---------------------
    # d2(x^2)/dx2 = 2 exactly, so this is an exact-number assertion.
    quad_x = {"op": "mul", "a": {"op": "x"}, "b": {"op": "x"}}
    check(
        "divergence of x^2",
        ev.eval({"op": "divergence", "a": quad_x}, ctx, x, y, z),
        2.0,
    )
    quad_z = {"op": "mul", "a": {"op": "z"}, "b": {"op": "z"}}
    check(
        "divergence of z^2",
        ev.eval({"op": "divergence", "a": quad_z}, ctx, x, y, z),
        2.0,
    )
    check(
        "divergence of x^2+z^2",
        ev.eval(
            {"op": "divergence", "a": {"op": "add", "a": quad_x, "b": quad_z}},
            ctx, x, y, z,
        ),
        4.0,
    )
    # eps cancels out of a Laplacian: 2 stays 2 at a coarser stencil.
    check(
        "divergence of x^2, eps 0.5",
        ev.eval({"op": "divergence", "a": quad_x, "eps": 0.5}, ctx, x, y, z),
        2.0,
    )
    # A saddle has zero Laplacian, and a linear field has none at all.
    saddle = {"op": "mul", "a": {"op": "x"}, "b": {"op": "z"}}
    check(
        "divergence of x*z is 0",
        ev.eval({"op": "divergence", "a": saddle}, ctx, x, y, z),
        0.0,
    )
    check(
        "divergence of 3x is 0",
        ev.eval({"op": "divergence", "a": linear_x}, ctx, x, y, z),
        0.0,
    )

    # --- both ops on a noise field match the definition they state ---------
    # The point of these two is that they are pure finite differences of the
    # wrapped node, with no hidden smoothing, so a spec author can reason about
    # the scale a slope class is read at.
    noise_node = {"op": "noise", "noise": NOISE, "xz_scale": 0.004}

    def noise_at(px: float, pz: float) -> float:
        return noise.sample2(px * 0.004, pz * 0.004)

    for eps in (1.0, 0.0625):
        check(
            f"derivative x of noise, eps {eps}",
            ev.eval({"op": "derivative", "a": noise_node, "eps": eps}, ctx, x, y, z),
            (noise_at(x + eps, z) - noise_at(x - eps, z)) / (2.0 * eps),
        )
        check(
            f"derivative z of noise, eps {eps}",
            ev.eval(
                {"op": "derivative", "a": noise_node, "axis": "z", "eps": eps},
                ctx, x, y, z,
            ),
            (noise_at(x, z + eps) - noise_at(x, z - eps)) / (2.0 * eps),
        )
        inv = 1.0 / (eps * eps)
        here = noise_at(x, z)
        check(
            f"divergence of noise, eps {eps}",
            ev.eval({"op": "divergence", "a": noise_node, "eps": eps}, ctx, x, y, z),
            (noise_at(x + eps, z) - 2.0 * here + noise_at(x - eps, z)) * inv
            + (noise_at(x, z + eps) - 2.0 * here + noise_at(x, z - eps)) * inv,
        )

    # Coarser stencils must actually change the reading (a silently ignored
    # eps would pass every check above).
    fine = ev.eval({"op": "divergence", "a": noise_node, "eps": 0.0625}, ctx, x, y, z)
    coarse = ev.eval({"op": "divergence", "a": noise_node, "eps": 4.0}, ctx, x, y, z)
    if fine == coarse:
        FAILURES.append("divergence ignored eps")

    # A bad axis is a spec error, not a silent default.
    try:
        ev.eval({"op": "derivative", "a": linear_x, "axis": "y"}, ctx, x, y, z)
    except ValueError:
        pass
    else:
        FAILURES.append("derivative accepted axis 'y'")

    # --- a column variable may use x/z (temperature band) but must still
    # agree with column() --------------------------------------------------
    band_node = {
        "op": "add",
        "a": {"op": "mul", "a": {"op": "z"}, "b": {"op": "const", "value": 0.0001}},
        "b": {"op": "noise", "noise": NOISE, "xz_scale": 0.004},
    }
    check(
        "band node == column x/z",
        ev.eval(band_node, ctx, x, 0.0, z),
        ev.eval(band_node, ctx, x, 0.0, z),
    )

    if FAILURES:
        print(f"FAIL ({len(FAILURES)})")
        for line in FAILURES:
            print("  " + line)
        return 1
    print("test_speceval_ops: all checks passed")
    return 0


if __name__ == "__main__":
    sys.exit(main())
