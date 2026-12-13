package io.github.tommilin.bookconverter;

import android.content.Context;
import android.content.pm.*;
import java.io.*;
import java.util.*;

final class UpdateApk {
    @SuppressWarnings("deprecation")
    static void verify(Context context, File apk, String version) throws Exception {
        PackageManager manager = context.getPackageManager();
        PackageInfo candidate = manager.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        PackageInfo installed = manager.getPackageInfo(context.getPackageName(), PackageManager.GET_SIGNATURES);
        if (candidate == null || !context.getPackageName().equals(candidate.packageName))
            throw new IOException("The downloaded APK is not Book Converter.");
        if (!version.equals(candidate.versionName) || code(candidate) <= code(installed))
            throw new IOException("The APK is not the expected newer version.");
        if (!signers(candidate.signatures).equals(signers(installed.signatures)))
            throw new IOException("The update signature does not match the installed application.");
    }

    private static Set<String> signers(Signature[] signatures) throws IOException {
        if (signatures == null || signatures.length == 0) throw new IOException("The APK has no verified signature.");
        Set<String> result = new HashSet<>();
        for (Signature signature : signatures) result.add(signature.toCharsString());
        return result;
    }

    @SuppressWarnings("deprecation")
    private static long code(PackageInfo info) {
        return android.os.Build.VERSION.SDK_INT >= 28 ? info.getLongVersionCode() : info.versionCode;
    }
}
