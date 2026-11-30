package io.github.th2006464.coexist;

import com.reandroid.arsc.chunk.xml.AndroidManifestBlock;
import com.reandroid.arsc.chunk.xml.ResXmlElement;
import java.io.File;

public final class ManifestTest {
    public static void main(String[] args) throws Exception {
        AndroidManifestBlock manifest = AndroidManifestBlock.empty();
        manifest.setPackageName("org.example.demo");
        ResXmlElement app = manifest.getOrCreateApplicationElement();
        ResXmlElement provider = app.newElement("provider");
        android(provider, "name", 0x01010003, ".TestProvider");
        android(provider, "authorities", 0x01010018, "org.example.demo.provider;other");
        CloneApk.rewriteManifest(manifest, "Demo · 共存版");
        check("org.example.demo.coexist", manifest.getPackageName());
        check("org.example.demo.TestProvider", provider.searchAttributeByName("name").getValueAsString());
        check("org.example.demo.coexist.provider;org.example.demo.coexist.other",
                provider.searchAttributeByName("authorities").getValueAsString());
        check("Demo · 共存版", manifest.getApplicationLabelString());
        if (args.length == 3) {
            java.security.KeyStore store = java.security.KeyStore.getInstance("PKCS12");
            try (java.io.FileInputStream keys = new java.io.FileInputStream(args[0])) {
                store.load(keys, "testing-only".toCharArray());
            }
            java.security.PrivateKey key = (java.security.PrivateKey) store.getKey("test", "testing-only".toCharArray());
            java.security.cert.X509Certificate cert = (java.security.cert.X509Certificate) store.getCertificate("test");
            File input = new File(args[1]);
            File output = new File(args[2]);
            CloneApk.build(input, output, output.getParentFile(), "Demo · 共存版", key, cert);
            try (java.util.zip.ZipFile apk = new java.util.zip.ZipFile(output);
                 java.io.InputStream stream = apk.getInputStream(apk.getEntry("resources.arsc"))) {
                com.reandroid.arsc.chunk.TableBlock table = com.reandroid.arsc.chunk.TableBlock.load(stream);
                check("org.example.demo.coexist", table.listPackages().iterator().next().getName());
            }
        }
        System.out.println("Manifest and package tests passed");
    }

    private static void android(ResXmlElement el, String name, int id, String value) {
        el.getOrCreateAndroidAttribute(name, id).setValueAsString(value);
    }

    private static void check(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
}
