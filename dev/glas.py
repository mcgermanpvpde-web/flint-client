"""Uebersetzt launcher/glas.hlsl mit dem DirectX-Compiler von Windows nach launcher/glas.ps."""
import ctypes as c, pathlib
ordner = pathlib.Path(__file__).resolve().parent.parent / 'launcher'
text = (ordner / 'glas.hlsl').read_bytes()
def blob(b):
    v = c.cast(c.cast(b, c.POINTER(c.c_void_p))[0], c.POINTER(c.c_void_p))
    return c.string_at(c.WINFUNCTYPE(c.c_void_p, c.c_void_p)(v[3])(b), c.WINFUNCTYPE(c.c_size_t, c.c_void_p)(v[4])(b))
fertig, fehler = c.c_void_p(), c.c_void_p()
hr = c.WinDLL('d3dcompiler_47').D3DCompile(text, c.c_size_t(len(text)), b'glas.hlsl', None, None, b'main', b'ps_3_0', 1 << 15, 0, c.byref(fertig), c.byref(fehler))
if fehler: print(blob(fehler).decode(errors='replace'))
if hr: raise SystemExit(1)
(ordner / 'glas.ps').write_bytes(blob(fertig)); print('glas.ps', len(blob(fertig)), 'Bytes')
