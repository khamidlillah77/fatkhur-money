package com.fatkhur.money.ai;

import java.net.URI;

/**
 * Identitas artefak runtime yang dipatok.
 *
 * Kenapa begini:
 *  - APK tidak lagi membawa rootfs (75 MB) dan bun (107 MB). Keduanya diunduh
 *    sekali saat pemasangan pertama dari URL rilis resmi upstream.
 *  - Ukuran dan SHA-256 adalah konstanta. Server tidak bisa mengganti isi
 *    artefak tanpa rilis aplikasi baru, dan unduhan yang menyimpang ditolak
 *    sebelum pernah diekstrak.
 *  - Jangan pernah memakai "latest" saat pemasangan: hasil pemasangan harus
 *    dapat direproduksi dari APK yang sama.
 */
public final class AsetRuntime {

    private AsetRuntime() { }

    /** Ubuntu base 24.04.3 arm64 (cdimage.ubuntu.com, rilis resmi). */
    public static final String ROOTFS_NAMA = "ubuntu-base-24.04.3-base-arm64.tar.gz";
    public static final URI ROOTFS_URL = URI.create(
        "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/"
            + "ubuntu-base-24.04.3-base-arm64.tar.gz");
    public static final long ROOTFS_BYTE = 29_865_086L;
    public static final String ROOTFS_SHA256 =
        "7b2dced6dd56ad5e4a813fa25c8de307b655fdabc6ea9213175a92c48dabb048";
    /** Ukuran tar setelah gunzip; dipakai hanya untuk progres ekstraksi. */
    public static final long ROOTFS_TAR_BYTE = 106_649_600L;

    /** Bun v1.4.2 linux-aarch64 (GitHub releases oven-sh/bun). */
    public static final String BUN_NAMA = "bun-linux-aarch64-v1.4.2.zip";
    public static final URI BUN_URL = URI.create(
        "https://github.com/oven-sh/bun/releases/download/bun-v1.4.2/bun-linux-aarch64.zip");
    public static final long BUN_ZIP_BYTE = 36_602_920L;
    public static final String BUN_ZIP_SHA256 =
        "54328bbc2d9c8e0c9f892c544d66c57a83b84139e34909e5ee81758f1ac8fda7";

    /** Entri tunggal di dalam zip bun, beserta hash binernya setelah diekstrak. */
    public static final String BUN_ENTRI = "bun-linux-aarch64/bun";
    public static final long BUN_BIN_BYTE = 79_420_872L;
    public static final String BUN_BIN_SHA256 =
        "616f267a34278ff5ac282df37ffdfba1d7141f4f6926bca99af2cd6ef3ad32b1";
}
