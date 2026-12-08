package com.ismartcoding.plain.tests;

import android.os.ParcelFileDescriptor;
import android.os.Process;
import com.ismartcoding.plain.rust.host.terminal.TerminalPtyNative;

/** Shell-UID app_process probe for the packaged JNI adapter; does not install an APK. */
public final class TerminalPtyLinkageSmoke {
    public static void main(String[] args) throws Exception {
        if (Process.myUid() != 2000) throw new AssertionError("Run as Android shell");
        TerminalPtyNative adapter = TerminalPtyNative.INSTANCE;
        long opened = adapter.open(80, 24);
        if (opened < 0) throw new AssertionError("Could not open PTY");
        try (ParcelFileDescriptor master = ParcelFileDescriptor.adoptFd((int) (opened >>> 32))) {
            if (!adapter.resize(master.getFd(), 96, 32)) throw new AssertionError("Could not resize PTY");
            if (adapter.resize(master.getFd(), 0, 32)) throw new AssertionError("Invalid PTY size accepted");
        }
        System.out.println("Terminal PTY JNI linkage passed");
    }
}
