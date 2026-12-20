import com.android.apksig.ApkVerifier;
import java.io.File;
import java.security.MessageDigest;
import java.util.HexFormat;

class CheckApk {
    public static void main(String[] args) throws Exception {
        var result = new ApkVerifier.Builder(new File(args[0])).build().verify();
        if (!result.isVerified() || result.getSignerCertificates().size() != 1) {
            throw new IllegalStateException("Se requiere una firma válida de un solo certificado");
        }
        var cert = result.getSignerCertificates().get(0);
        System.out.println(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(cert.getEncoded())));
    }
}
