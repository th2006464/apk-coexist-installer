package io.github.th2006464.coexist;

import com.android.apksig.ApkSigner;
import com.android.apksig.ApkVerifier;
import com.reandroid.arsc.chunk.PackageBlock;
import com.reandroid.arsc.chunk.TableBlock;
import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlAttribute;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Locale;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

final class CloneApk {
    private static final String ANDROID = "http://schemas.android.com/apk/res/android";
    private static final String RESOURCES = "resources.arsc";
    private static final String MANIFEST = "AndroidManifest.xml";
    private static final long MAX_APK = 1024L * 1024 * 1024;

    static void build(File input, File output, File work, String cloneLabel,
                      PrivateKey key, X509Certificate certificate) throws Exception {
        if (input.length() > MAX_APK) throw new IOException("APK 大小超过 1 GB。");
        File unsigned = File.createTempFile("unsigned-", ".apk", work);
        boolean verified = false;
        try {
            rewriteArchive(input, unsigned, cloneLabel);
            ApkSigner.SignerConfig signer = new ApkSigner.SignerConfig.Builder(
                    "Coexist", key, Collections.singletonList(certificate)).build();
            new ApkSigner.Builder(Collections.singletonList(signer))
                    .setInputApk(unsigned).setOutputApk(output)
                    .setAlignmentPreserved(false).setLibraryPageAlignmentBytes(16384)
                    .setV4SigningEnabled(false).build().sign();
            verified = new ApkVerifier.Builder(output).build().verify().isVerified();
            if (!verified) throw new IOException("生成的 APK 未通过签名校验。");
        } finally {
            unsigned.delete();
            if (!verified) output.delete();
        }
    }

    private static void rewriteArchive(File input, File unsigned, String label) throws IOException {
        try (ZipFile source = new ZipFile(input);
             ZipOutputStream target = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(unsigned)))) {
            ZipEntry manifestEntry = source.getEntry(MANIFEST);
            if (manifestEntry == null || manifestEntry.getSize() < 1 || manifestEntry.getSize() > 4 * 1024 * 1024) {
                throw new IOException("找不到有效的 APK 清单。请选择单体 APK。");
            }
            AndroidManifestBlock manifest;
            try (InputStream xml = source.getInputStream(manifestEntry)) {
                manifest = AndroidManifestBlock.load(xml);
            }
            String originalPackage = manifest.getPackageName();
            rewriteManifest(manifest, label);
            target.putNextEntry(new ZipEntry(MANIFEST));
            manifest.writeBytes(target);
            target.closeEntry();

            byte[] buffer = new byte[65536];
            Set<String> names = new HashSet<>();
            long uncompressed = 0;
            Enumeration<? extends ZipEntry> entries = source.entries();
            while (entries.hasMoreElements()) {
                ZipEntry original = entries.nextElement();
                String name = original.getName();
                if (!names.add(name)) throw new IOException("APK 含重复文件条目。");
                if (original.isDirectory() || name.equals(MANIFEST) || isSignature(name)) continue;
                if (RESOURCES.equals(name)) {
                    writeResources(source, original, target, originalPackage, manifest.getPackageName());
                    continue;
                }
                ZipEntry entry = new ZipEntry(name);
                if (original.getMethod() == ZipEntry.STORED) {
                    entry.setMethod(ZipEntry.STORED);
                    entry.setSize(original.getSize());
                    entry.setCrc(original.getCrc());
                }
                target.putNextEntry(entry);
                try (InputStream data = source.getInputStream(original)) {
                    int count;
                    while ((count = data.read(buffer)) != -1) {
                        uncompressed += count;
                        if (uncompressed > 2 * MAX_APK) throw new IOException("解压后的 APK 超过 2 GB。");
                        target.write(buffer, 0, count);
                    }
                }
                target.closeEntry();
            }
        }
    }

    private static void writeResources(ZipFile source, ZipEntry entry, ZipOutputStream target,
                                       String original, String clone) throws IOException {
        if (entry.getSize() < 1 || entry.getSize() > 32 * 1024 * 1024) {
            throw new IOException("资源表大小超出支持范围。");
        }
        TableBlock table;
        try (InputStream stream = source.getInputStream(entry)) {
            table = TableBlock.load(stream);
        }
        boolean renamed = false;
        for (PackageBlock resources : table.listPackages()) {
            if (original.equals(resources.getName())) {
                resources.setName(clone);
                renamed = true;
            }
        }
        if (!renamed) throw new IOException("资源表中找不到原应用包名。");
        byte[] bytes = table.getBytes();
        CRC32 crc = new CRC32();
        crc.update(bytes);
        ZipEntry rewritten = new ZipEntry(RESOURCES);
        rewritten.setMethod(ZipEntry.STORED);
        rewritten.setSize(bytes.length);
        rewritten.setCrc(crc.getValue());
        target.putNextEntry(rewritten);
        target.write(bytes);
        target.closeEntry();
    }

    private static boolean isSignature(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        if (upper.equals("STAMP-CERT-SHA256")) return true;
        if (!upper.startsWith("META-INF/")) return false;
        String leaf = upper.substring("META-INF/".length());
        return !leaf.contains("/") && (leaf.equals("MANIFEST.MF") || leaf.startsWith("SIG-")
                || leaf.endsWith(".SF") || leaf.endsWith(".RSA")
                || leaf.endsWith(".DSA") || leaf.endsWith(".EC"));
    }

    static void rewriteManifest(AndroidManifestBlock manifest, String label) throws IOException {
        ResXmlElement root = manifest.getManifestElement();
        ResXmlElement app = manifest.getApplicationElement();
        String original = manifest.getPackageName();
        if (root == null || app == null || original == null
                || !original.matches("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z][A-Za-z0-9_]*)+")
                || original.length() > 119) {
            throw new IOException("APK 包名或清单无效。");
        }
        if (manifest.isSplit() || root.hasAttribute(ANDROID, "isSplitRequired")
                || app.hasAttribute(ANDROID, "isSplitRequired") || root.getElement("uses-split") != null) {
            throw new IOException("该应用需要拆分 APK。请选择完整的单体 APK。");
        }
        if (root.hasAttribute(ANDROID, "sharedUserId")) {
            throw new IOException("该 APK 使用共享 UID，无法生成共存版。");
        }
        String clone = original + ".coexist";
        Set<String> permissions = new HashSet<>();
        Iterator<ResXmlElement> elements = root.recursiveElements();
        while (elements.hasNext()) {
            ResXmlElement element = elements.next();
            String tag = element.getName();
            if ("permission".equals(tag) || "permission-group".equals(tag) || "permission-tree".equals(tag)) {
                String permission = value(element, "name");
                if (permission != null) permissions.add(permission);
            }
        }
        elements = root.recursiveElements();
        while (elements.hasNext()) {
            ResXmlElement element = elements.next();
            String tag = element.getName();
            switch (tag) {
                case "application":
                    qualify(element, "appComponentFactory", original);
                    qualify(element, "backupAgent", original);
                    qualify(element, "manageSpaceActivity", original);
                    qualify(element, "zygotePreloadName", original);
                    qualify(element, "classLoader", original);
                    qualify(element, "name", original);
                    break;
                case "activity":
                case "activity-alias":
                case "service":
                case "receiver":
                case "provider":
                case "instrumentation":
                    qualify(element, "name", original);
                    qualify(element, "parentActivityName", original);
                    qualify(element, "targetActivity", original);
                    break;
                default:
                    break;
            }
            if ("provider".equals(tag) && element.getParentElement() == app) {
                ResXmlAttribute attr = element.searchAttribute(ANDROID, "authorities");
                if (attr == null || attr.getValueAsString() == null) {
                    throw new IOException("无法重写资源引用形式的 ContentProvider authority。");
                }
                String[] authorities = attr.getValueAsString().split(";", -1);
                for (int i = 0; i < authorities.length; i++) {
                    authorities[i] = rename(authorities[i], original, clone);
                }
                attr.setValueAsString(String.join(";", authorities));
            }
            if (tag.startsWith("uses-permission") || tag.equals("permission")
                    || tag.equals("permission-tree") || tag.equals("permission-group")) {
                renamePermission(element, "name", permissions, original, clone);
            }
            for (String attribute : new String[]{"permission", "readPermission", "writePermission", "permissionGroup"}) {
                renamePermission(element, attribute, permissions, original, clone);
            }
            for (String attribute : new String[]{"process", "taskAffinity", "targetPackage"}) {
                ResXmlAttribute attr = element.searchAttribute(ANDROID, attribute);
                String v = value(element, attribute);
                if (v != null && (v.equals(original) || v.startsWith(original + "."))) {
                    attr.setValueAsString(rename(v, original, clone));
                }
            }
        }
        manifest.setPackageName(clone);
        manifest.setApplicationLabel(label);
        for (ResXmlElement activity : manifest.listActivities()) {
            if (activity.hasAttribute(ANDROID, "label")) {
                activity.searchAttribute(ANDROID, "label").setValueAsString(label);
            }
        }
        manifest.refresh();
    }

    private static String rename(String value, String original, String clone) {
        if (value.equals(original) || value.startsWith(original + ".")) {
            return clone + value.substring(original.length());
        }
        return clone + "." + value;
    }

    private static String value(ResXmlElement element, String name) {
        ResXmlAttribute a = element.searchAttribute(ANDROID, name);
        return a == null ? null : a.getValueAsString();
    }

    private static void qualify(ResXmlElement element, String name, String original) {
        String v = value(element, name);
        if (v == null || v.isEmpty()) return;
        if (v.startsWith(".") || v.indexOf('.') == -1) {
            element.searchAttribute(ANDROID, name).setValueAsString(original + (v.startsWith(".") ? v : "." + v));
        }
    }

    private static void renamePermission(ResXmlElement element, String name, Set<String> permissions,
                                         String original, String clone) {
        String v = value(element, name);
        if (permissions.contains(v)) {
            element.searchAttribute(ANDROID, name).setValueAsString(rename(v, original, clone));
        }
    }
}
