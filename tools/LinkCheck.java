import java.io.*;
import java.lang.classfile.*;
import java.lang.classfile.constantpool.*;
import java.lang.constant.*;
import java.util.*;
import java.util.jar.*;

/** Prüft, ob alles, was die Mod-Datei benutzt, in einer anderen Minecraft-Version genauso vorhanden ist. */
public class LinkCheck {
    static final class Path_ {
        final List<JarFile> jars = new ArrayList<>();
        final Map<String, ClassModel> cache = new HashMap<>();
        Path_(String classpath) throws IOException {
            for (String p : classpath.split(File.pathSeparator)) if (p.endsWith(".jar")) jars.add(new JarFile(p));
        }
        ClassModel get(String name) {
            return cache.computeIfAbsent(name, n -> {
                try {
                    for (JarFile j : jars) {
                        var e = j.getJarEntry(n + ".class");
                        if (e != null) return ClassFile.of().parse(j.getInputStream(e).readAllBytes());
                    }
                    var in = ClassLoader.getSystemResourceAsStream(n + ".class");
                    return in == null ? null : ClassFile.of().parse(in.readAllBytes());
                } catch (IOException ex) { throw new UncheckedIOException(ex); }
            });
        }
        /** Sucht in der Klasse und allen Oberklassen. */
        boolean has(String owner, String name, String desc, boolean field) {
            ClassModel c = get(owner);
            if (c == null) return false;
            if (field) { for (var f : c.fields()) if (f.fieldName().equalsString(name) && f.fieldType().equalsString(desc)) return true; }
            else { for (var m : c.methods()) if (m.methodName().equalsString(name) && m.methodType().equalsString(desc)) return true; }
            if (c.superclass().isPresent() && has(c.superclass().get().asInternalName(), name, desc, field)) return true;
            for (var i : c.interfaces()) if (has(i.asInternalName(), name, desc, field)) return true;
            return false;
        }
    }

    static boolean game(String n) {
        return n.startsWith("net/minecraft/") || n.startsWith("com/mojang/") || n.startsWith("net/fabricmc/")
                || n.startsWith("org/lwjgl/");
    }

    public static void main(String[] args) throws Exception {
        String mod = args[0];
        Path_ base = new Path_(mod + File.pathSeparator + args[1]);
        Path_ target = new Path_(mod + File.pathSeparator + args[2]);
        Set<String> problems = new TreeSet<>();
        try (JarFile jar = new JarFile(mod)) {
            for (var entry : Collections.list(jar.entries())) {
                if (!entry.getName().endsWith(".class")) continue;
                ClassModel c = ClassFile.of().parse(jar.getInputStream(entry).readAllBytes());
                String self = c.thisClass().asInternalName();
                for (PoolEntry p : c.constantPool()) {
                    if (p instanceof ClassEntry ce && game(ce.asInternalName()) && target.get(ce.asInternalName()) == null)
                        problems.add(self + ": Klasse fehlt " + ce.asInternalName());
                    if (p instanceof MemberRefEntry ref) {
                        String owner = ref.owner().asInternalName(), name = ref.name().stringValue(), desc = ref.type().stringValue();
                        boolean field = p instanceof FieldRefEntry;
                        if (owner.startsWith("[") || !(game(owner) || owner.startsWith("net/trycore/"))) continue;
                        if (base.has(owner, name, desc, field) && !target.has(owner, name, desc, field))
                            problems.add(self + ": fehlt " + owner + "." + name + " " + desc);
                        ClassModel t = target.get(owner);
                        if (!field && t != null && t.flags().has(java.lang.reflect.AccessFlag.INTERFACE) != (p instanceof InterfaceMethodRefEntry))
                            problems.add(self + ": Klasse/Interface vertauscht " + owner);
                    }
                    if (p instanceof InvokeDynamicEntry indy
                            && indy.bootstrap().bootstrapMethod().reference().owner().asInternalName().equals("java/lang/invoke/LambdaMetafactory")) {
                        String d = MethodTypeDesc.ofDescriptor(indy.type().stringValue()).returnType().descriptorString();
                        String iface = d.substring(1, d.length() - 1);
                        String desc = ((MethodTypeEntry) indy.bootstrap().arguments().get(0)).descriptor().stringValue();
                        if (game(iface) && !target.has(iface, indy.name().stringValue(), desc, false))
                            problems.add(self + ": Lambda passt nicht " + iface + "." + indy.name().stringValue() + " " + desc);
                    }
                }
                // Überschriebene Methoden müssen auch dort noch etwas überschreiben
                List<String> parents = new ArrayList<>();
                c.superclass().ifPresent(s -> parents.add(s.asInternalName()));
                c.interfaces().forEach(i -> parents.add(i.asInternalName()));
                for (var m : c.methods()) {
                    String name = m.methodName().stringValue(), desc = m.methodType().stringValue();
                    if (name.startsWith("<")) continue;
                    for (String parent : parents)
                        if (base.has(parent, name, desc, false) && !target.has(parent, name, desc, false))
                            problems.add(self + ": überschreibt nicht mehr " + parent + "." + name + " " + desc);
                }
            }
        }
        problems.forEach(System.out::println);
        System.out.println(problems.isEmpty() ? "PASST" : problems.size() + " PROBLEME");
        System.exit(problems.isEmpty() ? 0 : 1);
    }
}
