package com.renstek.gamelauncher;

import android.content.Context;
import android.content.res.Resources;
import android.os.Build;
import java.io.IOException;
import java.io.InputStream;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.security.cert.Certificate;
import java.security.cert.CertificateException;
import java.security.cert.CertificateFactory;
import java.security.cert.X509Certificate;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;

/**
 * Android 5.0–7.1, GitHub'ın bugün kullandığı kök sertifikaları tanımaz; bağlantı kurulamaz. O telefonlarda
 * telefonun kendi listesine res/raw/kokler.txt içindekiler eklenir. Alan adı denetimi olduğu gibi kalır.
 */
final class Roots {
    private Roots() {}

    /** Yeni telefonda null: sistemin kendi denetimi yeter. */
    static SSLSocketFactory factory(Context c) {
        if (Build.VERSION.SDK_INT >= 26) {
            return null;
        }
        try (InputStream in = c.getResources().openRawResource(
                c.getResources().getIdentifier("kokler", "raw", c.getPackageName()))) {
            KeyStore k = KeyStore.getInstance(KeyStore.getDefaultType());
            k.load(null, null);
            int n = 0;
            for (Certificate x : CertificateFactory.getInstance("X.509").generateCertificates(in)) {
                k.setCertificateEntry("kok" + n++, x);
            }
            SSLContext s = SSLContext.getInstance("TLS");
            s.init(null, new TrustManager[] {both(manager(null), manager(k))}, null);
            return s.getSocketFactory();
        } catch (IOException | GeneralSecurityException | Resources.NotFoundException e) {
            return null; // sistemin kendi denetimiyle sürer
        }
    }

    private static X509TrustManager manager(KeyStore k) throws GeneralSecurityException {
        TrustManagerFactory f = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
        f.init(k);
        for (TrustManager t : f.getTrustManagers()) {
            if (t instanceof X509TrustManager) {
                return (X509TrustManager) t;
            }
        }
        throw new GeneralSecurityException("güven denetçisi yok");
    }

    /** Önce telefonun listesi, sonra bizimki: ikisinden biri zincirin tamamını kabul etmeli. */
    private static X509TrustManager both(X509TrustManager phone, X509TrustManager ours) {
        return new X509TrustManager() {
            @Override
            public void checkClientTrusted(X509Certificate[] c, String type) throws CertificateException {
                phone.checkClientTrusted(c, type);
            }

            @Override
            public void checkServerTrusted(X509Certificate[] c, String type) throws CertificateException {
                try {
                    phone.checkServerTrusted(c, type);
                } catch (CertificateException e) {
                    ours.checkServerTrusted(c, type);
                }
            }

            @Override
            public X509Certificate[] getAcceptedIssuers() {
                return phone.getAcceptedIssuers();
            }
        };
    }
}
