import com.google.gson.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
import org.objectweb.asm.tree.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class Remap {

    static Map<String, String> clsMap = new HashMap<>();       // named -> inter
    static Map<String, String> methodMap = new HashMap<>();    // owner#name+desc -> interName
    static Map<String, String> fieldMap = new HashMap<>();     // owner#name -> interName
    static Map<String, String> interToNamed = new HashMap<>(); // inter -> named
    static Map<String, String> globalMethod = new HashMap<>(); // name+desc -> interName（忽略 owner）
    static Map<String, String> superMap = new HashMap<>();      // class -> super class
    static Map<String, List<String>> ifaceMap = new HashMap<>(); // class -> interfaces

    public static void main(String[] args) throws Exception {
        String mapFile = args[0];
        Path inDir = Paths.get(args[1]);
        Path outJar = Paths.get(args[2]);

        JsonObject root = JsonParser.parseString(Files.readString(Paths.get(mapFile), StandardCharsets.UTF_8)).getAsJsonObject();
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("cls").entrySet()) { clsMap.put(e.getKey(), e.getValue().getAsString()); interToNamed.put(e.getValue().getAsString(), e.getKey()); }
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("method").entrySet()) {
            String k = e.getKey();
            String v = e.getValue().getAsString();
            methodMap.put(k, v);
            int h = k.indexOf('#');
            if (h > 0) globalMethod.putIfAbsent(k.substring(h + 1), v);
        }
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("field").entrySet()) fieldMap.put(e.getKey(), e.getValue().getAsString());

        // 加载继承树（args[3] 是 minecraft merged jar）
        if (args.length > 3) {
            try (java.util.zip.ZipFile zf = new java.util.zip.ZipFile(args[3])) {
                java.util.Enumeration<? extends java.util.zip.ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    java.util.zip.ZipEntry ze = en.nextElement();
                    if (!ze.getName().endsWith(".class")) continue;
                    try (java.io.InputStream is = zf.getInputStream(ze)) {
                        ClassReader cr = new ClassReader(is);
                        String cn = cr.getClassName();
                        superMap.put(cn, cr.getSuperName());
                        String[] itfs = cr.getInterfaces();
                        if (itfs != null && itfs.length > 0) ifaceMap.put(cn, Arrays.asList(itfs));
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }
        System.out.println("loaded cls=" + clsMap.size() + " method=" + methodMap.size() + " field=" + fieldMap.size() + " supertree=" + superMap.size());

        SimpleRemapper remapper = new SimpleRemapper(Collections.emptyMap()) {
            @Override
            public String map(String internalName) {
                String v = clsMap.get(internalName);
                return v != null ? v : internalName;
            }
            @Override
            public String mapMethodName(String owner, String name, String descriptor) {
                // 先沿继承链查（yarn 名）
                String hv = lookupMethod(owner, name, descriptor);
                if (hv != null) return hv;
                // owner 在 remap 过程中可能已是 intermediary，需要双向查
                String v = methodMap.get(owner + "#" + name + descriptor);
                if (v != null) return v;
                String namedOwner = interToNamed.get(owner);
                if (namedOwner != null) {
                    v = methodMap.get(namedOwner + "#" + name + descriptor);
                    if (v != null) return v;
                }
                // 描述符本身也需要换成 intermediary 再查
                String interDesc = remapDesc(descriptor);
                v = methodMap.get(owner + "#" + name + interDesc);
                if (v != null) return v;
                if (namedOwner != null) {
                    v = methodMap.get(namedOwner + "#" + name + interDesc);
                    if (v != null) return v;
                }
                // 继承方法：owner 是子类，用全局表按「名字+描述符」兜底
                v = globalMethod.get(name + descriptor);
                if (v != null) return v;
                v = globalMethod.get(name + interDesc);
                if (v != null) return v;
                return name;
            }
            @Override
            public String mapFieldName(String owner, String name, String descriptor) {
                String v = fieldMap.get(owner + "#" + name);
                if (v != null) return v;
                String namedOwner = interToNamed.get(owner);
                if (namedOwner != null) {
                    v = fieldMap.get(namedOwner + "#" + name);
                    if (v != null) return v;
                }
                return name;
            }
            private String remapDesc(String d) {
                if (d == null) return d;
                StringBuilder sb = new StringBuilder();
                int i = 0;
                while (i < d.length()) {
                    char c = d.charAt(i);
                    if (c == 'L') {
                        int semi = d.indexOf(';', i);
                        if (semi < 0) return d;
                        String inner = d.substring(i + 1, semi);
                        String mapped = clsMap.get(inner);
                        sb.append('L').append(mapped != null ? mapped : inner).append(';');
                        i = semi + 1;
                    } else { sb.append(c); i++; }
                }
                return sb.toString();
            }
        };

        Files.createDirectories(outJar.getParent());
        List<String> done = new ArrayList<>();

        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outJar))) {
            Files.walk(inDir).filter(p -> p.toString().endsWith(".class")).forEach(p -> {
                try {
                    byte[] raw = Files.readAllBytes(p);
                    ClassReader cr = new ClassReader(raw);
                    ClassWriter cw = new ClassWriter(0);
                    ClassRemapper cr2 = new ClassRemapper(cw, remapper);
                    cr.accept(cr2, ClassReader.EXPAND_FRAMES);
                    String rel = inDir.relativize(p).toString().replace('\\', '/');
                    // 类名也要 remap
                    String newRel = rel;
                    String clsInternal = rel.substring(0, rel.length() - 6);
                    String mapped = clsMap.get(clsInternal);
                    if (mapped != null) newRel = mapped + ".class";
                    zos.putNextEntry(new ZipEntry(newRel));
                    zos.write(cw.toByteArray());
                    zos.closeEntry();
                    done.add(rel + " -> " + newRel);
                } catch (Throwable t) {
                    System.out.println("ERR " + p + " : " + t);
                }
            });
        }
        System.out.println("remapped " + done.size() + " classes:");
        for (String d : done) System.out.println("  " + d);
    }
}
