# Genera los íconos PNG (plantilla y app) sin dependencias externas.
import struct, zlib, sys
def png(path, color):
    n = 192; rows = bytearray()
    for y in range(n):
        rows.append(0)
        for x in range(n):
            inside = (x-95.5)**2 + (y-95.5)**2 <= 92**2
            tile = any(abs(x-cx) <= 20 and abs(y-cy) <= 20 for cx in (70,122) for cy in (70,122))
            rows += bytes((255,255,255,255) if tile else (*color,255)) if inside else bytes(4)
    def chunk(t, d): return struct.pack('>I', len(d)) + t + d + struct.pack('>I', zlib.crc32(t+d))
    open(path,'wb').write(b'\x89PNG\r\n\x1a\n' + chunk(b'IHDR', struct.pack('>IIBBBBB', n,n,8,6,0,0,0))
        + chunk(b'IDAT', zlib.compress(bytes(rows),9)) + chunk(b'IEND', b''))
png('template/res/mipmap-xxxhdpi/ic_launcher.png', (69,90,100))
png('app/res/mipmap-xxxhdpi/ic_launcher.png', (103,80,164))
