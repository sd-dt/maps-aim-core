import com.google.gson.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class Remap2 {
    static Map<String, String> clsMap = new HashMap<>();
    static Map<String, String> methodMap = new HashMap<>();
    static Map<String, String> fieldMap = new HashMap<>();
    static Map<String, String> interToNamed = new HashMap<>();
    static Map<String, String> superMap = new HashMap<>();
    static Map<String, List<String>> ifaceMap = new HashMap<>();

    public static void main(String[] args) throws Exception {
        String mapFile = args[0];
        Path inDir = Paths.get(args[1]);
        Path outJar = Paths.get(args[2]);
        String mergedJar = args.length > 3 ? args[3] : null;

        JsonObject root = JsonParser.parseString(Files.readString(Paths.get(mapFile), StandardCharsets.UTF_8)).getAsJsonObject();
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("cls").entrySet()) {
            String k = e.getKey(), v = e.getValue().getAsString();
            clsMap.put(k, v);
            interToNamed.put(v, k);
        }
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("method").entrySet()) methodMap.put(e.getKey(), e.getValue().getAsString());
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("field").entrySet()) fieldMap.put(e.getKey(), e.getValue().getAsString());

        // 1. 从 merged jar 建继承树
        if (mergedJar != null && Files.exists(Paths.get(mergedJar))) {
            try (ZipFile zf = new ZipFile(mergedJar)) {
                Enumeration<? extends ZipEntry> en = zf.entries();
                while (en.hasMoreElements()) {
                    ZipEntry ze = en.nextElement();
                    if (!ze.getName().endsWith(".class")) continue;
                    try (InputStream is = zf.getInputStream(ze)) {
                        ClassReader cr = new ClassReader(is);
                        record(cr);
                    } catch (Throwable ignored) {}
                }
            }
        }

        // 2. 从输入目录建继承树（自己写的类）
        try (DirectoryStream<Path> ds = Files.newDirectoryStream(inDir)) { /* noop */ } catch (Exception ignored) {}
        Files.walk(inDir).filter(x -> x.toString().endsWith(".class")).forEach(x -> {
            try { record(new ClassReader(Files.readAllBytes(x))); } catch (Throwable ignored) {}
        });

        System.out.println("loaded cls=" + clsMap.size() + " method=" + methodMap.size() + " field=" + fieldMap.size() + " supertree=" + superMap.size());

        Remapper remapper = new Remapper() {
            @Override public String map(String internalName) {
                String v = clsMap.get(internalName);
                return v != null ? v : internalName;
            }
            @Override public String mapMethodName(String owner, String name, String descriptor) {
                String hv = lookupMethod(owner, name, descriptor);
                if (hv != null) return hv;
                String namedOwner = interToNamed.get(owner);
                if (namedOwner != null) {
                    hv = lookupMethod(namedOwner, name, descriptor);
                    if (hv != null) return hv;
                }
                return name;
            }
            @Override public String mapFieldName(String owner, String name, String descriptor) {
                String hv = lookupField(owner, name);
                if (hv != null) return hv;
                String namedOwner = interToNamed.get(owner);
                if (namedOwner != null) {
                    hv = lookupField(namedOwner, name);
                    if (hv != null) return hv;
                }
                return name;
            }
        };

        Files.createDirectories(outJar.getParent());
        List<String> done = new ArrayList<>();
        try (ZipOutputStream zos = new ZipOutputStream(Files.newOutputStream(outJar))) {
            List<Path> clsFiles = new ArrayList<>();
            Files.walk(inDir).filter(x -> x.toString().endsWith(".class")).forEach(clsFiles::add);
            for (Path p : clsFiles) {
                try {
                    byte[] raw = Files.readAllBytes(p);
                    ClassReader cr = new ClassReader(raw);
                    ClassWriter cw = new ClassWriter(0);
                    cr.accept(new ClassRemapper(cw, remapper), 0);
                    String rel = inDir.relativize(p).toString().replace('\\', '/');
                    String internal = rel.substring(0, rel.length() - 6);
                    String mapped = clsMap.get(internal);
                    if (mapped != null) rel = mapped + ".class";
                    zos.putNextEntry(new ZipEntry(rel));
                    zos.write(cw.toByteArray());
                    zos.closeEntry();
                    done.add(rel);
                } catch (Throwable t) {
                    System.out.println("ERR " + p + " : " + t);
                }
            }
        }
        System.out.println("remapped " + done.size() + " classes");
    }

    static void record(ClassReader cr) {
        String cn = cr.getClassName();
        superMap.put(cn, cr.getSuperName());
        String[] itfs = cr.getInterfaces();
        if (itfs != null && itfs.length > 0) ifaceMap.put(cn, Arrays.asList(itfs));
    }

    static String lookupField(String owner, String name) {
        String cur = owner;
        int guard = 0;
        while (cur != null && guard++ < 25) {
            String v = fieldMap.get(cur + "#" + name);
            if (v != null) return v;
            List<String> itfs = ifaceMap.get(cur);
            if (itfs != null) {
                for (String itf : itfs) {
                    String iv = lookupField(itf, name);
                    if (iv != null) return iv;
                }
            }
            cur = superMap.get(cur);
        }
        return null;
    }

    static String lookupMethod(String owner, String name, String descriptor) {
        String cur = owner;
        int guard = 0;
        while (cur != null && guard++ < 25) {
            String v = methodMap.get(cur + "#" + name + descriptor);
            if (v != null) return v;
            List<String> itfs = ifaceMap.get(cur);
            if (itfs != null) {
                for (String itf : itfs) {
                    String iv = lookupMethod(itf, name, descriptor);
                    if (iv != null) return iv;
                }
            }
            cur = superMap.get(cur);
        }
        return null;
    }
}
