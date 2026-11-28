package com.santi.webaapk;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.security.MessageDigest;
import java.security.PrivateKey;
import java.security.Signature;
import java.security.cert.X509Certificate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Personaliza la plantilla (manifest, archivos), la vuelve a empaquetar alineada
 * y la firma con APK Signature Scheme v2. Java puro, sin dependencias.
 */
final class ApkBuilder {
    private static final Charset UTF8 = Charset.forName("UTF-8");
    private static final Charset UTF16 = Charset.forName("UTF-16LE");

    static byte[] build(byte[] template, Map<String, String> manifestStrings,
                        Map<String, byte[]> replacedFiles, PrivateKey key, X509Certificate cert)
            throws Exception {
        List<Entry> entries = new ArrayList<Entry>();
        ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(template));
        for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) data.write(buf, 0, n);
            Entry entry = new Entry(e.getName(), data.toByteArray());
            if (entry.name.equals("AndroidManifest.xml")) {
                entry.data = patchManifest(entry.data, manifestStrings);
            }
            if (!replacedFiles.containsKey(entry.name)) entries.add(entry);
        }
        in.close();
        for (Map.Entry<String, byte[]> f : replacedFiles.entrySet()) {
            entries.add(new Entry(f.getKey(), f.getValue()));
        }
        return sign(zip(entries), key, cert);
    }

    private static final class Entry {
        final String name;
        byte[] data;

        Entry(String name, byte[] data) {
            this.name = name;
            this.data = data;
        }
    }

    // ---------- Manifest binario ----------

    /** Reemplaza cadenas completas dentro del string pool del XML compilado. */
    static byte[] patchManifest(byte[] xml, Map<String, String> replacements) throws IOException {
        ByteBuffer b = le(xml);
        final int pool = 8;
        if (b.getShort(pool) != 0x0001) throw new IOException("Manifest inesperado");
        int poolSize = b.getInt(pool + 4);
        int count = b.getInt(pool + 8);
        int styles = b.getInt(pool + 12);
        int flags = b.getInt(pool + 16);
        int stringsStart = b.getInt(pool + 20);
        if (styles != 0) throw new IOException("Manifest con estilos no soportado");
        boolean utf8 = (flags & 0x100) != 0;

        int[] offsets = new int[count];
        ByteArrayOutputStream strings = new ByteArrayOutputStream();
        int replaced = 0;
        for (int i = 0; i < count; i++) {
            int p = pool + stringsStart + b.getInt(pool + 28 + i * 4);
            String s;
            if (utf8) {
                p += (xml[p] & 0x80) != 0 ? 2 : 1;
                int len = xml[p++] & 0xff;
                if ((len & 0x80) != 0) len = ((len & 0x7f) << 8) | (xml[p++] & 0xff);
                s = new String(xml, p, len, UTF8);
            } else {
                int len = b.getShort(p) & 0xffff;
                p += 2;
                if ((len & 0x8000) != 0) {
                    len = ((len & 0x7fff) << 16) | (b.getShort(p) & 0xffff);
                    p += 2;
                }
                s = new String(xml, p, len * 2, UTF16);
            }
            String r = replacements.get(s);
            if (r != null) {
                s = r;
                replaced++;
            }
            offsets[i] = strings.size();
            if (utf8) {
                byte[] bytes = s.getBytes(UTF8);
                writeLen8(strings, s.length());
                writeLen8(strings, bytes.length);
                strings.write(bytes);
                strings.write(0);
            } else {
                if (s.length() > 0x7fff) throw new IOException("Texto demasiado largo");
                u16(strings, s.length());
                strings.write(s.getBytes(UTF16));
                u16(strings, 0);
            }
        }
        if (replaced < replacements.size()) throw new IOException("Plantilla incompatible");
        while (strings.size() % 4 != 0) strings.write(0);

        int newStart = 28 + count * 4;
        int newPoolSize = newStart + strings.size();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(xml, 0, 4);
        u32(out, xml.length - poolSize + newPoolSize);
        u16(out, 0x0001);
        u16(out, 28);
        u32(out, newPoolSize);
        u32(out, count);
        u32(out, 0);
        u32(out, flags & ~1); // ya no se garantiza que esté ordenado
        u32(out, newStart);
        u32(out, 0);
        for (int o : offsets) u32(out, o);
        strings.writeTo(out);
        out.write(xml, pool + poolSize, xml.length - pool - poolSize);
        return out.toByteArray();
    }

    private static void writeLen8(ByteArrayOutputStream out, int len) {
        if (len > 0x7f) out.write(0x80 | (len >> 8));
        out.write(len & 0xff);
    }

    // ---------- ZIP alineado ----------

    private static byte[][] zip(List<Entry> entries) throws IOException {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        ByteArrayOutputStream central = new ByteArrayOutputStream();
        for (Entry e : entries) {
            // Android 11+ exige resources.arsc sin comprimir y alineado a 4 bytes.
            boolean stored = e.name.equals("resources.arsc") || e.name.endsWith(".png");
            byte[] payload = stored ? e.data : deflate(e.data);
            byte[] name = e.name.getBytes(UTF8);
            CRC32 crc = new CRC32();
            crc.update(e.data);
            int offset = body.size();
            int padding = stored ? (4 - (offset + 30 + name.length) % 4) % 4 : 0;

            u32(body, 0x04034b50);
            header(body, stored, crc.getValue(), payload.length, e.data.length, name.length, padding);
            body.write(name);
            body.write(new byte[padding]);
            body.write(payload);

            u32(central, 0x02014b50);
            u16(central, 20);
            header(central, stored, crc.getValue(), payload.length, e.data.length, name.length, 0);
            u16(central, 0); // comentario
            u16(central, 0); // disco
            u16(central, 0); // atributos internos
            u32(central, 0); // atributos externos
            u32(central, offset);
            central.write(name);
        }
        ByteArrayOutputStream end = new ByteArrayOutputStream();
        u32(end, 0x06054b50);
        u16(end, 0);
        u16(end, 0);
        u16(end, entries.size());
        u16(end, entries.size());
        u32(end, central.size());
        u32(end, body.size());
        u16(end, 0);
        return new byte[][]{body.toByteArray(), central.toByteArray(), end.toByteArray()};
    }

    private static void header(ByteArrayOutputStream o, boolean stored, long crc, int compressed,
                               int size, int nameLength, int extraLength) {
        u16(o, 20);
        u16(o, 0x0800);              // nombres en UTF-8
        u16(o, stored ? 0 : 8);
        u16(o, 0);                   // hora
        u16(o, 0x21);                // fecha: 1980-01-01
        u32(o, (int) crc);
        u32(o, compressed);
        u32(o, size);
        u16(o, nameLength);
        u16(o, extraLength);
    }

    private static byte[] deflate(byte[] data) {
        Deflater d = new Deflater(9, true);
        d.setInput(data);
        d.finish();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        while (!d.finished()) out.write(buf, 0, d.deflate(buf));
        d.end();
        return out.toByteArray();
    }

    // ---------- Firma v2 ----------

    private static final int RSA_PKCS1_SHA256 = 0x0103;

    private static byte[] sign(byte[][] parts, PrivateKey key, X509Certificate cert) throws Exception {
        MessageDigest sha = MessageDigest.getInstance("SHA-256");
        ByteArrayOutputStream chunks = new ByteArrayOutputStream();
        int chunkCount = 0;
        for (byte[] part : parts) {
            for (int off = 0; off < part.length; off += 1 << 20) {
                int len = Math.min(1 << 20, part.length - off);
                sha.update((byte) 0xa5);
                sha.update(int32(len));
                sha.update(part, off, len);
                chunks.write(sha.digest());
                chunkCount++;
            }
        }
        sha.update((byte) 0x5a);
        sha.update(int32(chunkCount));
        byte[] digest = sha.digest(chunks.toByteArray());

        byte[] signedData = concat(
                prefixed(prefixed(concat(int32(RSA_PKCS1_SHA256), prefixed(digest)))),
                prefixed(prefixed(cert.getEncoded())),
                prefixed(new byte[0]));
        Signature signature = Signature.getInstance("SHA256withRSA");
        signature.initSign(key);
        signature.update(signedData);
        byte[] signer = concat(
                prefixed(signedData),
                prefixed(prefixed(concat(int32(RSA_PKCS1_SHA256), prefixed(signature.sign())))),
                prefixed(cert.getPublicKey().getEncoded()));
        byte[] v2 = prefixed(prefixed(signer));

        byte[] pair = concat(int64(v2.length + 4), int32(0x7109871a), v2);
        long blockSize = pair.length + 8 + 16;
        byte[] block = concat(int64(blockSize), pair, int64(blockSize),
                "APK Sig Block 42".getBytes(UTF8));

        byte[] end = parts[2].clone();
        le(end).putInt(16, parts[0].length + block.length);
        return concat(parts[0], block, parts[1], end);
    }

    // ---------- Utilidades ----------

    private static ByteBuffer le(byte[] b) {
        return ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN);
    }

    private static byte[] int32(int v) {
        return ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array();
    }

    private static byte[] int64(long v) {
        return ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array();
    }

    private static byte[] prefixed(byte[] data) throws IOException {
        return concat(int32(data.length), data);
    }

    private static byte[] concat(byte[]... parts) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (byte[] p : parts) out.write(p);
        return out.toByteArray();
    }

    private static void u16(ByteArrayOutputStream o, int v) {
        o.write(v & 0xff);
        o.write((v >>> 8) & 0xff);
    }

    private static void u32(ByteArrayOutputStream o, int v) {
        u16(o, v);
        u16(o, v >>> 16);
    }
}
