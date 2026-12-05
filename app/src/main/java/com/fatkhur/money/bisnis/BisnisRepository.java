package com.fatkhur.money.bisnis;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import com.fatkhur.money.DbHelper;
import com.fatkhur.money.Dompet;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Semua operasi database modul bisnis. Satu database, tetapi semua query bisnis
 *  memakai usaha_id > 0 agar tidak tercampur dengan data pribadi. */
public class BisnisRepository {

    private final DbHelper helper;
    private final SQLiteDatabase db;

    public BisnisRepository(Context ctx) {
        helper = DbHelper.get(ctx);
        db = helper.db();
    }

    public DbHelper helper() { return helper; }
    public SQLiteDatabase db() { return db; }

    // ===== Setup =====

    public boolean adaUsaha() {
        Cursor c = db.rawQuery("SELECT id FROM usaha LIMIT 1", null);
        try { return c.moveToFirst(); } finally { c.close(); }
    }

    public long usahaId() {
        Cursor c = db.rawQuery("SELECT id FROM usaha ORDER BY id LIMIT 1", null);
        try { return c.moveToFirst() ? c.getLong(0) : 0; } finally { c.close(); }
    }

    public String namaUsaha() {
        Cursor c = db.rawQuery("SELECT nama FROM usaha ORDER BY id LIMIT 1", null);
        try { return c.moveToFirst() ? c.getString(0) : "Usaha"; } finally { c.close(); }
    }

    public long buatUsaha(String nama, String dompetPertama) {
        if (adaUsaha()) return usahaId();
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("nama", nama == null || nama.trim().isEmpty() ? "Usaha Saya" : nama.trim());
            cv.put("created_at", System.currentTimeMillis());
            long uid = db.insert("usaha", null, cv);

            ContentValues w = new ContentValues();
            w.put("nama", dompetPertama == null || dompetPertama.trim().isEmpty() ? "Kas Usaha" : dompetPertama.trim());
            w.put("saldo_awal", 0);
            w.put("usaha_id", uid);
            db.insert("dompet", null, w);

            seedKategori(uid);
            db.setTransactionSuccessful();
            return uid;
        } finally {
            db.endTransaction();
        }
    }

    private void seedKategori(long uid) {
        Object[][] data = {
            {"Penjualan", "💰", 1, "penjualan"},
            {"Pembelian Stok", "📦", 0, "pembelian"},
            {"Biaya Operasional", "💸", 0, "biaya"},
            {"Modal", "🏦", 1, "modal"},
            {"Prive", "🚪", 0, "prive"},
            {"Pembayaran Piutang", "📥", 1, "piutang"},
            {"Pembayaran Utang", "📤", 0, "utang"},
        };
        for (Object[] row : data) {
            ContentValues cv = new ContentValues();
            cv.put("nama", (String) row[0]);
            cv.put("ikon", (String) row[1]);
            cv.put("jenis", (Integer) row[2]);
            cv.put("usaha_id", uid);
            cv.put("kelompok", (String) row[3]);
            db.insert("kategori", null, cv);
        }
    }

    public long kategoriId(String nama, int jenis, String kelompok) {
        Cursor c = db.rawQuery(
            "SELECT id FROM kategori WHERE LOWER(TRIM(nama))=LOWER(TRIM(?)) AND jenis=? AND usaha_id>0 ORDER BY id LIMIT 1",
            new String[]{nama, String.valueOf(jenis)});
        long id = 0;
        try { if (c.moveToFirst()) id = c.getLong(0); } finally { c.close(); }
        if (id > 0) return id;
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("ikon", "💸");
        cv.put("jenis", jenis);
        cv.put("usaha_id", Math.max(1, usahaId()));
        cv.put("kelompok", kelompok == null ? "umum" : kelompok);
        return db.insert("kategori", null, cv);
    }

    public long tambahDompetUsaha(String nama) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama == null || nama.trim().isEmpty() ? "Kas Usaha" : nama.trim());
        cv.put("saldo_awal", 0);
        cv.put("usaha_id", Math.max(1, usahaId()));
        return db.insert("dompet", null, cv);
    }

    // ===== Produk, varian, satuan =====

    public List<ModelBisnis.Produk> semuaProduk() {
        List<ModelBisnis.Produk> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT id, nama, kategori, satuan_dasar, punya_varian, wajib_serial, pakai_expiry, aktif " +
            "FROM produk WHERE aktif=1 ORDER BY nama", null);
        try {
            while (c.moveToNext()) {
                out.add(new ModelBisnis.Produk(c.getLong(0), c.getString(1), c.getString(2),
                    c.getString(3), c.getInt(4), c.getInt(5), c.getInt(6), c.getInt(7)));
            }
        } finally { c.close(); }
        return out;
    }

    public ModelBisnis.Produk produkById(long id) {
        Cursor c = db.rawQuery(
            "SELECT id, nama, kategori, satuan_dasar, punya_varian, wajib_serial, pakai_expiry, aktif " +
            "FROM produk WHERE id=?", new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                return new ModelBisnis.Produk(c.getLong(0), c.getString(1), c.getString(2),
                    c.getString(3), c.getInt(4), c.getInt(5), c.getInt(6), c.getInt(7));
            }
        } finally { c.close(); }
        return null;
    }

    public boolean nonaktifkanProduk(long id) {
        long stok = scalar(
            "SELECT COALESCE(SUM(b.qty_sisa),0) FROM batch b JOIN varian v ON v.id=b.varian_id " +
            "WHERE v.produk_id=?", new String[]{String.valueOf(id)});
        if (stok > 0) return false;
        ContentValues cv = new ContentValues();
        cv.put("aktif", 0);
        db.update("produk", cv, "id=?", new String[]{String.valueOf(id)});
        return true;
    }

    public long tambahProduk(String nama, String kategori, String satuanDasar,
                             boolean punyaVarian, boolean wajibSerial, boolean pakaiExpiry,
                             String namaVarianAwal, String barcodeAwal, long hargaJualAwal) {
        db.beginTransaction();
        try {
            ContentValues cv = new ContentValues();
            cv.put("usaha_id", Math.max(1, usahaId()));
            cv.put("nama", nama);
            cv.put("kategori", kategori == null ? "" : kategori);
            cv.put("satuan_dasar", satuanDasar);
            cv.put("punya_varian", punyaVarian ? 1 : 0);
            cv.put("wajib_serial", wajibSerial ? 1 : 0);
            cv.put("pakai_expiry", pakaiExpiry ? 1 : 0);
            cv.put("aktif", 1);
            cv.put("created_at", System.currentTimeMillis());
            long produkId = db.insert("produk", null, cv);

            long varianId = tambahVarianInternal(produkId,
                namaVarianAwal == null || namaVarianAwal.trim().isEmpty() ? "Default" : namaVarianAwal.trim(),
                "", barcodeAwal, 0);
            long satuanId = tambahSatuanInternal(produkId, satuanDasar, 1, true);
            setHarga(varianId, satuanId, Math.max(0, hargaJualAwal));

            db.setTransactionSuccessful();
            return produkId;
        } finally {
            db.endTransaction();
        }
    }

    public long tambahVarian(long produkId, String nama, String sku, String barcode, long stokMinimum) {
        db.beginTransaction();
        try {
            long id = tambahVarianInternal(produkId, nama, sku, barcode, stokMinimum);
            db.setTransactionSuccessful();
            return id;
        } finally { db.endTransaction(); }
    }

    private long tambahVarianInternal(long produkId, String nama, String sku, String barcode, long stokMinimum) {
        cekBarcodeUnik(barcode, 0);
        ContentValues cv = new ContentValues();
        cv.put("produk_id", produkId);
        cv.put("nama_varian", nama == null ? "" : nama);
        cv.put("sku", sku == null ? "" : sku);
        cv.put("barcode", barcode == null ? "" : barcode.trim());
        cv.put("stok_minimum", Math.max(0, stokMinimum));
        long varianId = db.insert("varian", null, cv);

        List<Long> satuan = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id FROM satuan_produk WHERE produk_id=?", new String[]{String.valueOf(produkId)});
        try {
            while (c.moveToNext()) satuan.add(c.getLong(0));
        } finally { c.close(); }
        for (long sid : satuan) setHarga(varianId, sid, 0);
        return varianId;
    }

    public long tambahSatuan(long produkId, String nama, long faktor) {
        db.beginTransaction();
        try {
            long id = tambahSatuanInternal(produkId, nama, faktor, false);
            db.setTransactionSuccessful();
            return id;
        } finally { db.endTransaction(); }
    }

    private long tambahSatuanInternal(long produkId, String nama, long faktor, boolean dasar) {
        ContentValues cv = new ContentValues();
        cv.put("produk_id", produkId);
        cv.put("nama", nama == null ? "" : nama);
        cv.put("faktor_ke_dasar", Math.max(1, faktor));
        cv.put("is_dasar", dasar ? 1 : 0);
        long satuanId = db.insert("satuan_produk", null, cv);

        List<Long> varian = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id FROM varian WHERE produk_id=?", new String[]{String.valueOf(produkId)});
        try {
            while (c.moveToNext()) varian.add(c.getLong(0));
        } finally { c.close(); }
        for (long vid : varian) setHarga(vid, satuanId, 0);
        return satuanId;
    }

    public void setBarcodeVarian(long varianId, String barcode) {
        cekBarcodeUnik(barcode, varianId);
        ContentValues cv = new ContentValues();
        cv.put("barcode", barcode == null ? "" : barcode.trim());
        db.update("varian", cv, "id=?", new String[]{String.valueOf(varianId)});
    }

    private void cekBarcodeUnik(String barcode, long kecualiVarianId) {
        if (barcode == null || barcode.trim().isEmpty()) return;
        Cursor c = db.rawQuery(
            "SELECT id FROM varian WHERE LOWER(TRIM(barcode))=LOWER(TRIM(?)) AND id<>? LIMIT 1",
            new String[]{barcode.trim(), String.valueOf(kecualiVarianId)});
        try {
            if (c.moveToFirst()) throw new IllegalArgumentException("Barcode sudah dipakai varian lain");
        } finally { c.close(); }
    }

    public void setHarga(long varianId, long satuanId, long harga) {
        ContentValues cv = new ContentValues();
        cv.put("varian_id", varianId);
        cv.put("satuan_id", satuanId);
        cv.put("harga_jual", Math.max(0, harga));
        db.insertWithOnConflict("harga_varian", null, cv, SQLiteDatabase.CONFLICT_REPLACE);
    }

    public long hargaJual(long varianId, long satuanId) {
        Cursor c = db.rawQuery(
            "SELECT harga_jual FROM harga_varian WHERE varian_id=? AND satuan_id=?",
            new String[]{String.valueOf(varianId), String.valueOf(satuanId)});
        try { return c.moveToFirst() ? c.getLong(0) : 0; } finally { c.close(); }
    }

    public List<ModelBisnis.Varian> varianByProduk(long produkId) {
        return varianQuery("WHERE v.produk_id=? AND v.aktif=1", new String[]{String.valueOf(produkId)});
    }

    public List<ModelBisnis.Varian> semuaVarian() {
        return varianQuery("WHERE v.aktif=1 AND p.aktif=1", new String[]{});
    }

    public ModelBisnis.Varian varianById(long id) {
        List<ModelBisnis.Varian> l = varianQuery("WHERE v.id=?", new String[]{String.valueOf(id)});
        return l.isEmpty() ? null : l.get(0);
    }

    public ModelBisnis.Varian varianByBarcode(String barcode) {
        if (barcode == null || barcode.trim().isEmpty()) return null;
        List<ModelBisnis.Varian> l = varianQuery(
            "WHERE v.barcode=? AND v.aktif=1 AND p.aktif=1",
            new String[]{barcode.trim()});
        return l.isEmpty() ? null : l.get(0);
    }

    public List<ModelBisnis.Serial> serialTersedia(long varianId) {
        List<ModelBisnis.Serial> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT id, varian_id, batch_id, nomor_seri, status, tanggal_masuk, hpp " +
            "FROM serial WHERE varian_id=? AND status=0 ORDER BY tanggal_masuk, id",
            new String[]{String.valueOf(varianId)});
        try {
            while (c.moveToNext()) {
                out.add(new ModelBisnis.Serial(c.getLong(0), c.getLong(1), c.getLong(2),
                    c.getString(3), c.getInt(4), c.getLong(5), c.getLong(6)));
            }
        } finally { c.close(); }
        return out;
    }

    public ModelBisnis.Serial serialById(long id) {
        Cursor c = db.rawQuery(
            "SELECT id, varian_id, batch_id, nomor_seri, status, tanggal_masuk, hpp FROM serial WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                return new ModelBisnis.Serial(c.getLong(0), c.getLong(1), c.getLong(2),
                    c.getString(3), c.getInt(4), c.getLong(5), c.getLong(6));
            }
        } finally { c.close(); }
        return null;
    }

    private List<ModelBisnis.Varian> varianQuery(String where, String[] args) {
        List<ModelBisnis.Varian> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT v.id, v.produk_id, p.nama, v.sku, v.nama_varian, v.barcode, v.stok_minimum, " +
            "COALESCE((SELECT SUM(b.qty_sisa) FROM batch b WHERE b.varian_id=v.id),0) AS stok, " +
            "p.satuan_dasar, p.wajib_serial FROM varian v JOIN produk p ON p.id=v.produk_id " +
            where + " ORDER BY p.nama, v.id", args);
        try {
            while (c.moveToNext()) {
                out.add(new ModelBisnis.Varian(c.getLong(0), c.getLong(1), c.getString(2),
                    c.getString(3), c.getString(4), c.getString(5), c.getLong(6),
                    c.getLong(7), c.getString(8), c.getInt(9)));
            }
        } finally { c.close(); }
        return out;
    }

    public List<ModelBisnis.Satuan> satuanByProduk(long produkId, long varianId) {
        List<ModelBisnis.Satuan> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT s.id, s.produk_id, s.nama, s.faktor_ke_dasar, s.is_dasar, " +
            "COALESCE((SELECT harga_jual FROM harga_varian h WHERE h.varian_id=? AND h.satuan_id=s.id),0) " +
            "FROM satuan_produk s WHERE s.produk_id=? ORDER BY s.is_dasar DESC, s.faktor_ke_dasar",
            new String[]{String.valueOf(varianId), String.valueOf(produkId)});
        try {
            while (c.moveToNext()) {
                out.add(new ModelBisnis.Satuan(c.getLong(0), c.getLong(1), c.getString(2),
                    c.getLong(3), c.getInt(4), c.getLong(5)));
            }
        } finally { c.close(); }
        return out;
    }

    public ModelBisnis.Satuan satuanById(long id) {
        Cursor c = db.rawQuery(
            "SELECT id, produk_id, nama, faktor_ke_dasar, is_dasar FROM satuan_produk WHERE id=?",
            new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                return new ModelBisnis.Satuan(c.getLong(0), c.getLong(1), c.getString(2),
                    c.getLong(3), c.getInt(4), 0);
            }
        } finally { c.close(); }
        return null;
    }

    // ===== Pelanggan / supplier =====

    public List<ModelBisnis.Pelanggan> semuaPelanggan() {
        List<ModelBisnis.Pelanggan> out = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id, nama, telepon, catatan FROM pelanggan WHERE aktif=1 ORDER BY nama", null);
        try {
            while (c.moveToNext()) out.add(new ModelBisnis.Pelanggan(c.getLong(0), c.getString(1), c.getString(2), c.getString(3)));
        } finally { c.close(); }
        return out;
    }

    public long tambahPelanggan(String nama, String telepon, String catatan) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("telepon", telepon == null ? "" : telepon);
        cv.put("catatan", catatan == null ? "" : catatan);
        return db.insert("pelanggan", null, cv);
    }

    public List<ModelBisnis.Supplier> semuaSupplier() {
        List<ModelBisnis.Supplier> out = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id, nama, telepon, catatan FROM supplier WHERE aktif=1 ORDER BY nama", null);
        try {
            while (c.moveToNext()) out.add(new ModelBisnis.Supplier(c.getLong(0), c.getString(1), c.getString(2), c.getString(3)));
        } finally { c.close(); }
        return out;
    }

    public long tambahSupplier(String nama, String telepon, String catatan) {
        ContentValues cv = new ContentValues();
        cv.put("nama", nama);
        cv.put("telepon", telepon == null ? "" : telepon);
        cv.put("catatan", catatan == null ? "" : catatan);
        return db.insert("supplier", null, cv);
    }

    // ===== Restock / pembelian =====

    public long restock(long supplierId, long dompetId, long dibayar, String catatan,
                        List<ModelBisnis.ItemBeli> items) {
        if (items == null || items.isEmpty()) throw new IllegalArgumentException("Belum ada item");
        long total = 0;
        for (ModelBisnis.ItemBeli i : items) {
            if (i.qty <= 0) throw new IllegalArgumentException("Qty harus lebih dari 0");
            if (i.hargaSatuan < 0) throw new IllegalArgumentException("Harga tidak valid");
            total += i.subtotal;
        }
        if (total <= 0) throw new IllegalArgumentException("Total harus lebih dari 0");
        if (dibayar < 0 || dibayar > total) throw new IllegalArgumentException("Pembayaran tidak valid");
        Dompet wallet = helper.dompetById(dompetId);
        if (wallet.id <= 0 || !wallet.usaha()) throw new IllegalArgumentException("Pilih dompet usaha");
        if (dibayar > 0 && helper.saldoDompet(wallet) < dibayar) {
            throw new IllegalArgumentException("Saldo " + wallet.nama + " tidak cukup");
        }

        db.beginTransaction();
        try {
            long uid = Math.max(1, usahaId());
            long now = System.currentTimeMillis();
            String nomor = "BLI-" + now;
            ContentValues cv = new ContentValues();
            cv.put("usaha_id", uid);
            cv.put("supplier_id", supplierId);
            cv.put("nomor", nomor);
            cv.put("tanggal", now);
            cv.put("total", total);
            cv.put("dibayar", dibayar);
            cv.put("dompet_id", dompetId);
            cv.put("void", 0);
            cv.put("catatan", catatan == null ? "" : catatan);
            long pembelianId = db.insert("pembelian", null, cv);

            for (ModelBisnis.ItemBeli i : items) {
                ContentValues icv = new ContentValues();
                icv.put("pembelian_id", pembelianId);
                icv.put("varian_id", i.varianId);
                icv.put("satuan_id", i.satuanId);
                icv.put("qty", i.qty);
                icv.put("faktor", i.faktor);
                icv.put("qty_dasar", i.qtyDasar);
                icv.put("harga_satuan", i.hargaSatuan);
                icv.put("subtotal", i.subtotal);
                icv.put("batch_id", 0);
                long itemId = db.insert("pembelian_item", null, icv);

                long hppPerDasar = i.faktor > 0 ? Math.round((double) i.hargaSatuan / i.faktor) : i.hargaSatuan;
                ContentValues bcv = new ContentValues();
                bcv.put("varian_id", i.varianId);
                bcv.put("kode_batch", i.kodeBatch);
                bcv.put("qty_awal", i.qtyDasar);
                bcv.put("qty_sisa", i.qtyDasar);
                bcv.put("hpp_per_dasar", hppPerDasar);
                bcv.put("hpp_total", i.subtotal);
                bcv.put("hpp_terpakai", 0);
                bcv.put("tanggal_masuk", now);
                bcv.put("tanggal_expiry", i.tanggalExpiry);
                bcv.put("supplier_id", supplierId);
                bcv.put("pembelian_item_id", itemId);
                long batchId = db.insert("batch", null, bcv);

                ContentValues u = new ContentValues();
                u.put("batch_id", batchId);
                db.update("pembelian_item", u, "id=?", new String[]{String.valueOf(itemId)});

                ModelBisnis.Varian varian = varianById(i.varianId);
                boolean wajib = varian != null && varian.wajibSerial;
                if (wajib && i.serials.size() != i.qtyDasar) {
                    throw new IllegalArgumentException("Nomor seri wajib diisi sesuai qty");
                }
                if (!i.serials.isEmpty()) {
                    if (i.serials.size() != i.qtyDasar) {
                        throw new IllegalArgumentException("Jumlah nomor seri harus sama dengan qty dasar");
                    }
                    long hppSerial = i.qtyDasar > 0 ? Math.round((double) i.subtotal / i.qtyDasar) : 0;
                    Set<String> unik = new HashSet<>();
                    for (String sn : i.serials) {
                        String n = sn == null ? "" : sn.trim();
                        if (n.isEmpty()) throw new IllegalArgumentException("Nomor seri tidak boleh kosong");
                        if (!unik.add(n.toLowerCase())) throw new IllegalArgumentException("Nomor seri ganda: " + n);
                        Cursor cek = db.rawQuery(
                            "SELECT id FROM serial WHERE varian_id=? AND LOWER(TRIM(nomor_seri))=LOWER(?) LIMIT 1",
                            new String[]{String.valueOf(i.varianId), n});
                        try {
                            if (cek.moveToFirst()) throw new IllegalArgumentException("Nomor seri sudah ada: " + n);
                        } finally { cek.close(); }
                        ContentValues scv = new ContentValues();
                        scv.put("varian_id", i.varianId);
                        scv.put("batch_id", batchId);
                        scv.put("nomor_seri", n);
                        scv.put("status", 0);
                        scv.put("tanggal_masuk", now);
                        scv.put("penjualan_item_id", 0);
                        scv.put("hpp", hppSerial);
                        db.insert("serial", null, scv);
                    }
                }
            }

            if (dibayar > 0) {
                catatKas(0, dibayar, kategoriId("Pembelian Stok", 0, "pembelian"),
                    dompetId, "Restock " + nomor, "pembelian", pembelianId, now);
            }

            db.setTransactionSuccessful();
            return pembelianId;
        } finally {
            db.endTransaction();
        }
    }

    // ===== Penjualan =====

    public long jual(long pelangganId, long dompetId, long dibayar, String catatan,
                     List<ModelBisnis.ItemJual> items) {
        if (items == null || items.isEmpty()) throw new IllegalArgumentException("Belum ada item");
        long total = 0;
        for (ModelBisnis.ItemJual i : items) {
            if (i.qty <= 0) throw new IllegalArgumentException("Qty harus lebih dari 0");
            total += i.subtotal;
        }
        if (total <= 0) throw new IllegalArgumentException("Total harus lebih dari 0");
        if (dibayar < 0 || dibayar > total) throw new IllegalArgumentException("Pembayaran tidak valid");
        Dompet wallet = helper.dompetById(dompetId);
        if (wallet.id <= 0 || !wallet.usaha()) throw new IllegalArgumentException("Pilih dompet usaha");

        db.beginTransaction();
        try {
            long uid = Math.max(1, usahaId());
            long now = System.currentTimeMillis();
            String nomor = "JL-" + now;
            ContentValues cv = new ContentValues();
            cv.put("usaha_id", uid);
            cv.put("pelanggan_id", pelangganId);
            cv.put("nomor", nomor);
            cv.put("tanggal", now);
            cv.put("total", total);
            cv.put("dibayar", dibayar);
            cv.put("dompet_id", dompetId);
            cv.put("void", 0);
            cv.put("catatan", catatan == null ? "" : catatan);
            long penjualanId = db.insert("penjualan", null, cv);

            for (ModelBisnis.ItemJual i : items) {
                ModelBisnis.Varian varian = varianById(i.varianId);
                if (varian != null && varian.wajibSerial && i.serialIds.isEmpty()) {
                    throw new IllegalStateException("Pilih nomor seri untuk " + varian.label());
                }
                if (!i.serialIds.isEmpty() && i.serialIds.size() != i.qtyDasar) {
                    throw new IllegalStateException("Jumlah nomor seri harus sama dengan qty");
                }
                long stok = i.serialIds.isEmpty() ? stokVarian(i.varianId) : i.serialIds.size();
                if (stok < i.qtyDasar) {
                    throw new IllegalStateException("Stok " + (varian == null ? "barang" : varian.label()) + " kurang. Sisa " + stok);
                }

                ContentValues icv = new ContentValues();
                icv.put("penjualan_id", penjualanId);
                icv.put("varian_id", i.varianId);
                icv.put("satuan_id", i.satuanId);
                icv.put("qty", i.qty);
                icv.put("faktor", i.faktor);
                icv.put("qty_dasar", i.qtyDasar);
                icv.put("harga_satuan", i.hargaSatuan);
                icv.put("subtotal", i.subtotal);
                icv.put("hpp_total", 0);
                long itemId = db.insert("penjualan_item", null, icv);

                long hppTotal = i.serialIds.isEmpty()
                    ? alokasiFifo(itemId, i.varianId, i.qtyDasar)
                    : alokasiSerial(itemId, i.varianId, i.serialIds);
                ContentValues u = new ContentValues();
                u.put("hpp_total", hppTotal);
                db.update("penjualan_item", u, "id=?", new String[]{String.valueOf(itemId)});
            }

            if (dibayar > 0) {
                catatKas(1, dibayar, kategoriId("Penjualan", 1, "penjualan"),
                    dompetId, "Penjualan " + nomor, "penjualan", penjualanId, now);
            }

            db.setTransactionSuccessful();
            return penjualanId;
        } finally {
            db.endTransaction();
        }
    }

    private long stokVarian(long varianId) {
        Cursor c = db.rawQuery(
            "SELECT COALESCE(SUM(qty_sisa),0) FROM batch WHERE varian_id=?",
            new String[]{String.valueOf(varianId)});
        try { return c.moveToFirst() ? c.getLong(0) : 0; } finally { c.close(); }
    }

    private long alokasiFifo(long itemId, long varianId, long butuh) {
        long hppTotal = 0;
        long sisa = butuh;
        List<long[]> batches = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT id, qty_sisa, hpp_total, hpp_terpakai FROM batch " +
            "WHERE varian_id=? AND qty_sisa>0 ORDER BY tanggal_masuk, id",
            new String[]{String.valueOf(varianId)});
        try {
            while (c.moveToNext()) {
                batches.add(new long[]{c.getLong(0), c.getLong(1), c.getLong(2), c.getLong(3)});
            }
        } finally { c.close(); }

        for (long[] b : batches) {
            if (sisa <= 0) break;
            long batchId = b[0];
            long qtySisa = b[1];
            long costTotal = b[2];
            long costTerpakai = b[3];
            long take = Math.min(sisa, qtySisa);
            long remainingCost = Math.max(0, costTotal - costTerpakai);
            long hpp;
            if (take >= qtySisa) {
                hpp = remainingCost;
            } else {
                hpp = Math.round((double) remainingCost * take / qtySisa);
                hpp = Math.min(hpp, remainingCost);
            }
            db.execSQL("UPDATE batch SET qty_sisa=qty_sisa-?, hpp_terpakai=hpp_terpakai+? WHERE id=?",
                new Object[]{take, hpp, batchId});
            ContentValues pb = new ContentValues();
            pb.put("penjualan_item_id", itemId);
            pb.put("batch_id", batchId);
            pb.put("qty_dasar", take);
            pb.put("hpp_total", hpp);
            db.insert("penjualan_batch", null, pb);
            hppTotal += hpp;
            sisa -= take;
        }
        if (sisa > 0) throw new IllegalStateException("Stok tidak cukup");
        return hppTotal;
    }

    private long alokasiSerial(long itemId, long varianId, List<Long> serialIds) {
        long hppTotal = 0;
        Set<Long> unik = new HashSet<>();
        for (long sid : serialIds) {
            if (!unik.add(sid)) throw new IllegalStateException("Nomor seri ganda dipilih");
            ModelBisnis.Serial s = serialById(sid);
            if (s == null || s.varianId != varianId) throw new IllegalStateException("Nomor seri tidak cocok");
            if (s.status != 0) throw new IllegalStateException("Nomor seri sudah keluar: " + s.nomor);

            Cursor c = db.rawQuery("SELECT qty_sisa FROM batch WHERE id=?", new String[]{String.valueOf(s.batchId)});
            long qty;
            try {
                if (!c.moveToFirst()) throw new IllegalStateException("Batch nomor seri hilang");
                qty = c.getLong(0);
            } finally { c.close(); }
            if (qty <= 0) throw new IllegalStateException("Batch nomor seri sudah habis");

            db.execSQL("UPDATE batch SET qty_sisa=qty_sisa-1, hpp_terpakai=hpp_terpakai+? WHERE id=?",
                new Object[]{s.hpp, s.batchId});
            ContentValues pb = new ContentValues();
            pb.put("penjualan_item_id", itemId);
            pb.put("batch_id", s.batchId);
            pb.put("qty_dasar", 1);
            pb.put("hpp_total", s.hpp);
            db.insert("penjualan_batch", null, pb);

            ContentValues su = new ContentValues();
            su.put("status", 1);
            su.put("penjualan_item_id", itemId);
            db.update("serial", su, "id=?", new String[]{String.valueOf(sid)});
            hppTotal += s.hpp;
        }
        return hppTotal;
    }

    private void catatKas(int jenis, long nominal, long kategoriId, long dompetId,
                          String ket, String refTipe, long refId, long waktu) {
        ContentValues cv = new ContentValues();
        cv.put("jenis", jenis);
        cv.put("nominal", nominal);
        cv.put("kategori_id", kategoriId);
        cv.put("dompet_id", dompetId);
        cv.put("keterangan", ket);
        cv.put("waktu", waktu);
        cv.put("usaha_id", Math.max(1, usahaId()));
        cv.put("ref_tipe", refTipe);
        cv.put("ref_id", refId);
        db.insert("transaksi", null, cv);
    }

    // ===== Pembayaran piutang / utang =====

    public void bayarPiutang(long penjualanId, long nominal, long dompetId, String catatan) {
        Cursor c = db.rawQuery("SELECT total, dibayar, void, retur FROM penjualan WHERE id=?",
            new String[]{String.valueOf(penjualanId)});
        long total, dibayar; int voided, retur;
        try {
            if (!c.moveToFirst()) throw new IllegalArgumentException("Penjualan tidak ditemukan");
            total = c.getLong(0); dibayar = c.getLong(1); voided = c.getInt(2); retur = c.getInt(3);
        } finally { c.close(); }
        if (voided != 0) throw new IllegalArgumentException("Penjualan sudah dibatalkan");
        if (retur != 0) throw new IllegalArgumentException("Penjualan sudah diretur");
        long sisa = Math.max(0, total - dibayar);
        if (nominal <= 0 || nominal > sisa) throw new IllegalArgumentException("Nominal melebihi sisa piutang");
        Dompet wallet = helper.dompetById(dompetId);
        if (wallet.id <= 0 || !wallet.usaha()) throw new IllegalArgumentException("Pilih dompet usaha");

        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            ContentValues cv = new ContentValues();
            cv.put("arah", "piutang");
            cv.put("ref_id", penjualanId);
            cv.put("tanggal", now);
            cv.put("nominal", nominal);
            cv.put("dompet_id", dompetId);
            cv.put("catatan", catatan == null ? "" : catatan);
            long bayarId = db.insert("pembayaran", null, cv);
            db.execSQL("UPDATE penjualan SET dibayar=dibayar+? WHERE id=?", new Object[]{nominal, penjualanId});
            catatKas(1, nominal, kategoriId("Pembayaran Piutang", 1, "piutang"),
                dompetId, "Pembayaran piutang", "pembayaran", bayarId, now);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    public void bayarUtang(long pembelianId, long nominal, long dompetId, String catatan) {
        Cursor c = db.rawQuery("SELECT total, dibayar, void, retur FROM pembelian WHERE id=?",
            new String[]{String.valueOf(pembelianId)});
        long total, dibayar; int voided, retur;
        try {
            if (!c.moveToFirst()) throw new IllegalArgumentException("Pembelian tidak ditemukan");
            total = c.getLong(0); dibayar = c.getLong(1); voided = c.getInt(2); retur = c.getInt(3);
        } finally { c.close(); }
        if (voided != 0) throw new IllegalArgumentException("Pembelian sudah dibatalkan");
        if (retur != 0) throw new IllegalArgumentException("Pembelian sudah diretur");
        long sisa = Math.max(0, total - dibayar);
        if (nominal <= 0 || nominal > sisa) throw new IllegalArgumentException("Nominal melebihi sisa utang");
        Dompet wallet = helper.dompetById(dompetId);
        if (wallet.id <= 0 || !wallet.usaha()) throw new IllegalArgumentException("Pilih dompet usaha");
        if (helper.saldoDompet(wallet) < nominal) throw new IllegalArgumentException("Saldo dompet tidak cukup");

        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            ContentValues cv = new ContentValues();
            cv.put("arah", "utang");
            cv.put("ref_id", pembelianId);
            cv.put("tanggal", now);
            cv.put("nominal", nominal);
            cv.put("dompet_id", dompetId);
            cv.put("catatan", catatan == null ? "" : catatan);
            long bayarId = db.insert("pembayaran", null, cv);
            db.execSQL("UPDATE pembelian SET dibayar=dibayar+? WHERE id=?", new Object[]{nominal, pembelianId});
            catatKas(0, nominal, kategoriId("Pembayaran Utang", 0, "utang"),
                dompetId, "Pembayaran utang", "pembayaran", bayarId, now);
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    // ===== Biaya, modal, prive =====

    public void tambahBiaya(long dompetId, long nominal, String kategori, String catatan) {
        if (nominal <= 0) throw new IllegalArgumentException("Nominal tidak valid");
        Dompet wallet = helper.dompetById(dompetId);
        if (wallet.id <= 0 || !wallet.usaha()) throw new IllegalArgumentException("Pilih dompet usaha");
        if (helper.saldoDompet(wallet) < nominal) throw new IllegalArgumentException("Saldo dompet tidak cukup");
        long kat = kategoriId(kategori == null || kategori.trim().isEmpty() ? "Biaya Operasional" : kategori.trim(),
            0, "biaya");
        catatKas(0, nominal, kat, dompetId, catatan == null ? "" : catatan,
            "biaya", 0, System.currentTimeMillis());
    }

    public void transferModal(long dariDompetPribadi, long keDompetUsaha, long nominal, String ket) {
        if (nominal <= 0) throw new IllegalArgumentException("Nominal tidak valid");
        if (!helper.transferDana(dariDompetPribadi, keDompetUsaha, nominal,
            ket == null || ket.trim().isEmpty() ? "Modal usaha" : ket)) {
            throw new IllegalArgumentException("Transfer gagal. Cek saldo dompet pribadi");
        }
    }

    public void transferPrive(long dariDompetUsaha, long keDompetPribadi, long nominal, String ket) {
        if (nominal <= 0) throw new IllegalArgumentException("Nominal tidak valid");
        if (!helper.transferDana(dariDompetUsaha, keDompetPribadi, nominal,
            ket == null || ket.trim().isEmpty() ? "Prive" : ket)) {
            throw new IllegalArgumentException("Transfer gagal. Cek saldo dompet usaha");
        }
    }

    // ===== Void =====

    public void voidPenjualan(long id) {
        db.beginTransaction();
        try {
            Cursor c = db.rawQuery("SELECT void, retur FROM penjualan WHERE id=?", new String[]{String.valueOf(id)});
            int voided, retur;
            try {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Penjualan tidak ditemukan");
                voided = c.getInt(0);
                retur = c.getInt(1);
            } finally { c.close(); }
            if (voided != 0) throw new IllegalArgumentException("Sudah dibatalkan");
            if (retur != 0) throw new IllegalArgumentException("Penjualan sudah diretur");

            List<long[]> alloc = new ArrayList<>();
            Cursor b = db.rawQuery(
                "SELECT pb.batch_id, pb.qty_dasar, pb.hpp_total FROM penjualan_batch pb " +
                "JOIN penjualan_item pi ON pi.id=pb.penjualan_item_id WHERE pi.penjualan_id=?",
                new String[]{String.valueOf(id)});
            try {
                while (b.moveToNext()) alloc.add(new long[]{b.getLong(0), b.getLong(1), b.getLong(2)});
            } finally { b.close(); }
            for (long[] a : alloc) {
                db.execSQL("UPDATE batch SET qty_sisa=qty_sisa+?, hpp_terpakai=MAX(0,hpp_terpakai-?) WHERE id=?",
                    new Object[]{a[1], a[2], a[0]});
            }
            db.execSQL("UPDATE serial SET status=0, penjualan_item_id=0 " +
                "WHERE penjualan_item_id IN (SELECT id FROM penjualan_item WHERE penjualan_id=?)", new Object[]{id});

            hapusPembayaran("piutang", id);
            db.execSQL("DELETE FROM transaksi WHERE ref_tipe='penjualan' AND ref_id=?", new Object[]{id});
            db.execSQL("DELETE FROM penjualan_batch WHERE penjualan_item_id IN (SELECT id FROM penjualan_item WHERE penjualan_id=?)", new Object[]{id});
            db.execSQL("DELETE FROM penjualan_item WHERE penjualan_id=?", new Object[]{id});
            ContentValues cv = new ContentValues();
            cv.put("void", 1);
            cv.put("dibayar", 0);
            db.update("penjualan", cv, "id=?", new String[]{String.valueOf(id)});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    public void voidPembelian(long id) {
        db.beginTransaction();
        try {
            Cursor c = db.rawQuery("SELECT void, retur FROM pembelian WHERE id=?", new String[]{String.valueOf(id)});
            int voided, retur;
            try {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Pembelian tidak ditemukan");
                voided = c.getInt(0);
                retur = c.getInt(1);
            } finally { c.close(); }
            if (voided != 0) throw new IllegalArgumentException("Sudah dibatalkan");
            if (retur != 0) throw new IllegalArgumentException("Pembelian sudah diretur");

            Cursor cek = db.rawQuery(
                "SELECT COUNT(*) FROM batch b JOIN pembelian_item pi ON pi.batch_id=b.id " +
                "WHERE pi.pembelian_id=? AND b.qty_sisa < b.qty_awal",
                new String[]{String.valueOf(id)});
            long terjual;
            try { cek.moveToFirst(); terjual = cek.getLong(0); } finally { cek.close(); }
            if (terjual > 0) throw new IllegalArgumentException("Stok sudah terjual sebagian; tidak bisa dibatalkan");

            db.execSQL("UPDATE batch SET qty_sisa=0, hpp_terpakai=hpp_total WHERE id IN " +
                "(SELECT batch_id FROM pembelian_item WHERE pembelian_id=?)", new Object[]{id});
            db.execSQL("UPDATE serial SET status=2 WHERE batch_id IN " +
                "(SELECT batch_id FROM pembelian_item WHERE pembelian_id=?)", new Object[]{id});
            hapusPembayaran("utang", id);
            db.execSQL("DELETE FROM transaksi WHERE ref_tipe='pembelian' AND ref_id=?", new Object[]{id});
            ContentValues cv = new ContentValues();
            cv.put("void", 1);
            cv.put("dibayar", 0);
            db.update("pembelian", cv, "id=?", new String[]{String.valueOf(id)});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    // ===== Retur =====

    public void returPenjualan(long id, String catatan) {
        db.beginTransaction();
        try {
            Cursor c = db.rawQuery("SELECT total, dibayar, dompet_id, void, retur FROM penjualan WHERE id=?",
                new String[]{String.valueOf(id)});
            long total, dibayar, dompet;
            int voided, retur;
            try {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Penjualan tidak ditemukan");
                total = c.getLong(0); dibayar = c.getLong(1); dompet = c.getLong(2);
                voided = c.getInt(3); retur = c.getInt(4);
            } finally { c.close(); }
            if (voided != 0) throw new IllegalArgumentException("Penjualan sudah dibatalkan");
            if (retur != 0) throw new IllegalArgumentException("Penjualan sudah diretur");

            List<long[]> alloc = new ArrayList<>();
            Cursor b = db.rawQuery(
                "SELECT pb.batch_id, pb.qty_dasar, pb.hpp_total FROM penjualan_batch pb " +
                "JOIN penjualan_item pi ON pi.id=pb.penjualan_item_id WHERE pi.penjualan_id=?",
                new String[]{String.valueOf(id)});
            try {
                while (b.moveToNext()) alloc.add(new long[]{b.getLong(0), b.getLong(1), b.getLong(2)});
            } finally { b.close(); }
            for (long[] a : alloc) {
                db.execSQL("UPDATE batch SET qty_sisa=qty_sisa+?, hpp_terpakai=MAX(0,hpp_terpakai-?) WHERE id=?",
                    new Object[]{a[1], a[2], a[0]});
            }
            db.execSQL("UPDATE serial SET status=0, penjualan_item_id=0 " +
                "WHERE penjualan_item_id IN (SELECT id FROM penjualan_item WHERE penjualan_id=?)", new Object[]{id});

            long now = System.currentTimeMillis();
            ContentValues r = new ContentValues();
            r.put("tipe", "jual");
            r.put("ref_id", id);
            r.put("tanggal", now);
            r.put("total", total);
            r.put("dompet_id", dompet);
            r.put("catatan", catatan == null ? "" : catatan);
            long returId = db.insert("retur", null, r);

            if (dibayar > 0) {
                catatKas(0, dibayar, kategoriId("Retur Penjualan", 0, "retur"),
                    dompet, "Retur penjualan", "retur", returId, now);
            }
            db.execSQL("UPDATE penjualan SET retur=1 WHERE id=?", new Object[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    public void returPembelian(long id, String catatan) {
        db.beginTransaction();
        try {
            Cursor c = db.rawQuery("SELECT total, dibayar, dompet_id, void, retur FROM pembelian WHERE id=?",
                new String[]{String.valueOf(id)});
            long total, dibayar, dompet;
            int voided, retur;
            try {
                if (!c.moveToFirst()) throw new IllegalArgumentException("Pembelian tidak ditemukan");
                total = c.getLong(0); dibayar = c.getLong(1); dompet = c.getLong(2);
                voided = c.getInt(3); retur = c.getInt(4);
            } finally { c.close(); }
            if (voided != 0) throw new IllegalArgumentException("Pembelian sudah dibatalkan");
            if (retur != 0) throw new IllegalArgumentException("Pembelian sudah diretur");

            Cursor cek = db.rawQuery(
                "SELECT COUNT(*) FROM batch b JOIN pembelian_item pi ON pi.batch_id=b.id " +
                "WHERE pi.pembelian_id=? AND b.qty_sisa < b.qty_awal",
                new String[]{String.valueOf(id)});
            long terjual;
            try { cek.moveToFirst(); terjual = cek.getLong(0); } finally { cek.close(); }
            if (terjual > 0) throw new IllegalArgumentException("Stok sudah terjual sebagian; retur penuh tidak bisa");

            db.execSQL("UPDATE batch SET qty_sisa=0, hpp_terpakai=hpp_total WHERE id IN " +
                "(SELECT batch_id FROM pembelian_item WHERE pembelian_id=?)", new Object[]{id});
            db.execSQL("UPDATE serial SET status=2 WHERE batch_id IN " +
                "(SELECT batch_id FROM pembelian_item WHERE pembelian_id=?)", new Object[]{id});

            long now = System.currentTimeMillis();
            ContentValues r = new ContentValues();
            r.put("tipe", "beli");
            r.put("ref_id", id);
            r.put("tanggal", now);
            r.put("total", total);
            r.put("dompet_id", dompet);
            r.put("catatan", catatan == null ? "" : catatan);
            long returId = db.insert("retur", null, r);

            if (dibayar > 0) {
                catatKas(1, dibayar, kategoriId("Retur Pembelian", 1, "retur"),
                    dompet, "Retur pembelian", "retur", returId, now);
            }
            db.execSQL("UPDATE pembelian SET retur=1 WHERE id=?", new Object[]{id});
            db.setTransactionSuccessful();
        } finally { db.endTransaction(); }
    }

    // ===== Stock opname =====

    public long sesuaikanStok(long varianId, long qtyAktual, String catatan) {
        ModelBisnis.Varian varian = varianById(varianId);
        if (varian == null) throw new IllegalArgumentException("Varian tidak ditemukan");
        if (varian.wajibSerial) {
            throw new IllegalArgumentException("Opname produk berserial belum didukung; gunakan retur/void");
        }
        long sistem = stokVarian(varianId);
        if (qtyAktual < 0) throw new IllegalArgumentException("Qty aktual tidak valid");
        long selisih = qtyAktual - sistem;
        if (selisih == 0) return 0;

        db.beginTransaction();
        try {
            long now = System.currentTimeMillis();
            long nilai;
            if (selisih < 0) {
                nilai = kurangiStokFifo(varianId, -selisih);
            } else {
                long hppRata = rataHpp(varianId);
                long cost = hppRata * selisih;
                ContentValues bcv = new ContentValues();
                bcv.put("varian_id", varianId);
                bcv.put("kode_batch", "OPNAME");
                bcv.put("qty_awal", selisih);
                bcv.put("qty_sisa", selisih);
                bcv.put("hpp_per_dasar", hppRata);
                bcv.put("hpp_total", cost);
                bcv.put("hpp_terpakai", 0);
                bcv.put("tanggal_masuk", now);
                bcv.put("tanggal_expiry", 0);
                bcv.put("supplier_id", 0);
                bcv.put("pembelian_item_id", 0);
                db.insert("batch", null, bcv);
                nilai = -cost;
            }
            ContentValues o = new ContentValues();
            o.put("varian_id", varianId);
            o.put("tanggal", now);
            o.put("qty_sistem", sistem);
            o.put("qty_aktual", qtyAktual);
            o.put("selisih", selisih);
            o.put("nilai", nilai);
            o.put("catatan", catatan == null ? "" : catatan);
            db.insert("opname", null, o);
            db.setTransactionSuccessful();
            return selisih;
        } finally { db.endTransaction(); }
    }

    private long kurangiStokFifo(long varianId, long qty) {
        List<long[]> batches = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT id, qty_sisa, hpp_total, hpp_terpakai FROM batch " +
            "WHERE varian_id=? AND qty_sisa>0 ORDER BY tanggal_masuk, id",
            new String[]{String.valueOf(varianId)});
        try {
            while (c.moveToNext()) batches.add(new long[]{c.getLong(0), c.getLong(1), c.getLong(2), c.getLong(3)});
        } finally { c.close(); }
        long sisa = qty, cost = 0;
        for (long[] b : batches) {
            if (sisa <= 0) break;
            long take = Math.min(sisa, b[1]);
            long remaining = Math.max(0, b[2] - b[3]);
            long nilai = take >= b[1] ? remaining : Math.min(Math.round((double) remaining * take / b[1]), remaining);
            db.execSQL("UPDATE batch SET qty_sisa=qty_sisa-?, hpp_terpakai=hpp_terpakai+? WHERE id=?",
                new Object[]{take, nilai, b[0]});
            cost += nilai;
            sisa -= take;
        }
        if (sisa > 0) throw new IllegalStateException("Stok tidak cukup untuk opname");
        return cost;
    }

    private long rataHpp(long varianId) {
        Cursor c = db.rawQuery(
            "SELECT COALESCE(SUM(qty_sisa),0), COALESCE(SUM(hpp_total-hpp_terpakai),0) " +
            "FROM batch WHERE varian_id=? AND qty_sisa>0",
            new String[]{String.valueOf(varianId)});
        try {
            if (c.moveToFirst() && c.getLong(0) > 0) {
                return Math.round((double) c.getLong(1) / c.getLong(0));
            }
        } finally { c.close(); }
        return 0;
    }

    // ===== Peringatan & struk =====

    public List<ModelBisnis.StokBaris> stokMenipis() {
        List<ModelBisnis.StokBaris> out = new ArrayList<>();
        for (ModelBisnis.StokBaris s : stok()) if (s.rendah()) out.add(s);
        return out;
    }

    public List<ModelBisnis.Batch> batchExpiry(int hari) {
        List<ModelBisnis.Batch> out = new ArrayList<>();
        long batas = System.currentTimeMillis() + Math.max(1, hari) * 24L * 60L * 60L * 1000L;
        Cursor c = db.rawQuery(
            "SELECT b.id, b.varian_id, p.nama || CASE WHEN v.nama_varian='' THEN '' ELSE ' · ' || v.nama_varian END, " +
            "b.kode_batch, b.qty_awal, b.qty_sisa, b.hpp_per_dasar, b.hpp_total, b.hpp_terpakai, " +
            "b.tanggal_masuk, b.tanggal_expiry FROM batch b " +
            "JOIN varian v ON v.id=b.varian_id JOIN produk p ON p.id=v.produk_id " +
            "WHERE b.qty_sisa>0 AND b.tanggal_expiry>0 AND b.tanggal_expiry<=? " +
            "ORDER BY b.tanggal_expiry, b.id", new String[]{String.valueOf(batas)});
        try {
            while (c.moveToNext()) {
                out.add(new ModelBisnis.Batch(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3),
                    c.getLong(4), c.getLong(5), c.getLong(6), c.getLong(7), c.getLong(8),
                    c.getLong(9), c.getLong(10)));
            }
        } finally { c.close(); }
        return out;
    }

    public ModelBisnis.PenjualanDetail detailPenjualan(long id) {
        ModelBisnis.PenjualanDetail d = new ModelBisnis.PenjualanDetail();
        Cursor c = db.rawQuery(
            "SELECT p.id, p.nomor, COALESCE(pl.nama,'Umum'), p.tanggal, p.total, p.dibayar, " +
            "COALESCE(dp.nama,''), p.void, p.retur FROM penjualan p " +
            "LEFT JOIN pelanggan pl ON pl.id=p.pelanggan_id LEFT JOIN dompet dp ON dp.id=p.dompet_id " +
            "WHERE p.id=?", new String[]{String.valueOf(id)});
        try {
            if (c.moveToFirst()) {
                d.penjualan = new ModelBisnis.Penjualan(c.getLong(0), c.getString(1), c.getString(2),
                    c.getLong(3), c.getLong(4), c.getLong(5), c.getString(6), c.getInt(7), c.getInt(8));
            }
        } finally { c.close(); }
        if (d.penjualan == null) return null;

        Cursor i = db.rawQuery(
            "SELECT p.nama || CASE WHEN v.nama_varian='' THEN '' ELSE ' · ' || v.nama_varian END, " +
            "COALESCE(s.nama,''), pi.qty, pi.harga_satuan, pi.subtotal FROM penjualan_item pi " +
            "JOIN varian v ON v.id=pi.varian_id JOIN produk p ON p.id=v.produk_id " +
            "LEFT JOIN satuan_produk s ON s.id=pi.satuan_id WHERE pi.penjualan_id=? ORDER BY pi.id",
            new String[]{String.valueOf(id)});
        try {
            while (i.moveToNext()) {
                d.items.add(new ModelBisnis.ItemStruk(i.getString(0), i.getString(1),
                    i.getLong(2), i.getLong(3), i.getLong(4)));
            }
        } finally { i.close(); }
        return d;
    }

    private void hapusPembayaran(String arah, long refId) {
        List<Long> ids = new ArrayList<>();
        Cursor c = db.rawQuery("SELECT id FROM pembayaran WHERE arah=? AND ref_id=?",
            new String[]{arah, String.valueOf(refId)});
        try {
            while (c.moveToNext()) ids.add(c.getLong(0));
        } finally { c.close(); }
        for (long id : ids) {
            db.execSQL("DELETE FROM transaksi WHERE ref_tipe='pembayaran' AND ref_id=?", new Object[]{id});
        }
        db.delete("pembayaran", "arah=? AND ref_id=?", new String[]{arah, String.valueOf(refId)});
    }

    // ===== Laporan =====

    public ModelBisnis.Ringkasan ringkasan() {
        ModelBisnis.Ringkasan r = new ModelBisnis.Ringkasan();
        r.kas = helper.totalSaldoUsaha();
        r.nilaiStok = scalar("SELECT COALESCE(SUM(hpp_total-hpp_terpakai),0) FROM batch WHERE qty_sisa>0");
        r.piutang = scalar("SELECT COALESCE(SUM(total-dibayar),0) FROM penjualan WHERE void=0 AND retur=0 AND total>dibayar");
        r.utang = scalar("SELECT COALESCE(SUM(total-dibayar),0) FROM pembelian WHERE void=0 AND retur=0 AND total>dibayar");
        r.modalDisetor = scalar(
            "SELECT COALESCE((SELECT SUM(t.nominal) FROM transfer t JOIN dompet a ON a.id=t.dari_id " +
            "JOIN dompet b ON b.id=t.ke_id WHERE a.usaha_id=0 AND b.usaha_id>0),0) + " +
            "COALESCE((SELECT SUM(tr.nominal) FROM transaksi tr JOIN kategori k ON k.id=tr.kategori_id " +
            "WHERE tr.usaha_id>0 AND tr.jenis=1 AND k.kelompok='modal'),0)");
        r.prive = scalar(
            "SELECT COALESCE((SELECT SUM(t.nominal) FROM transfer t JOIN dompet a ON a.id=t.dari_id " +
            "JOIN dompet b ON b.id=t.ke_id WHERE a.usaha_id>0 AND b.usaha_id=0),0) + " +
            "COALESCE((SELECT SUM(tr.nominal) FROM transaksi tr JOIN kategori k ON k.id=tr.kategori_id " +
            "WHERE tr.usaha_id>0 AND tr.jenis=0 AND k.kelompok='prive'),0)");

        long awalHari = awalHari();
        long awalBulan = awalBulan();
        r.penjualanHariIni = scalar("SELECT COALESCE(SUM(total),0) FROM penjualan WHERE void=0 AND retur=0 AND tanggal>=?",
            new String[]{String.valueOf(awalHari)});
        r.penjualanBulanIni = scalar("SELECT COALESCE(SUM(total),0) FROM penjualan WHERE void=0 AND retur=0 AND tanggal>=?",
            new String[]{String.valueOf(awalBulan)});
        long hppBulan = scalar(
            "SELECT COALESCE(SUM(pi.hpp_total),0) FROM penjualan_item pi JOIN penjualan p ON p.id=pi.penjualan_id " +
            "WHERE p.void=0 AND p.retur=0 AND p.tanggal>=?", new String[]{String.valueOf(awalBulan)});
        long biayaBulan = scalar(
            "SELECT COALESCE(SUM(tr.nominal),0) FROM transaksi tr JOIN kategori k ON k.id=tr.kategori_id " +
            "WHERE tr.usaha_id>0 AND tr.jenis=0 AND k.kelompok='biaya' AND tr.waktu>=?",
            new String[]{String.valueOf(awalBulan)});
        long opnameBulan = scalar("SELECT COALESCE(SUM(nilai),0) FROM opname WHERE tanggal>=?",
            new String[]{String.valueOf(awalBulan)});
        r.labaKotorBulanIni = r.penjualanBulanIni - hppBulan;
        r.labaBersihBulanIni = r.labaKotorBulanIni - biayaBulan - opnameBulan;
        long kasBulan = scalar(
            "SELECT COALESCE(SUM(CASE WHEN jenis=1 THEN nominal ELSE -nominal END),0) " +
            "FROM transaksi WHERE usaha_id>0 AND waktu>=?", new String[]{String.valueOf(awalBulan)});
        long transferBulan = scalar(
            "SELECT COALESCE(SUM(CASE WHEN b.usaha_id>0 AND a.usaha_id=0 THEN t.nominal " +
            "WHEN a.usaha_id>0 AND b.usaha_id=0 THEN -t.nominal ELSE 0 END),0) " +
            "FROM transfer t JOIN dompet a ON a.id=t.dari_id JOIN dompet b ON b.id=t.ke_id " +
            "WHERE t.waktu>=?", new String[]{String.valueOf(awalBulan)});
        r.arusKasBulanIni = kasBulan + transferBulan;
        r.asetBersih = r.kas + r.nilaiStok + r.piutang - r.utang;
        return r;
    }

    public List<ModelBisnis.PenjualanVarian> penjualanPerVarianBulanIni() {
        List<ModelBisnis.PenjualanVarian> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT v.id, p.nama, v.nama_varian, COALESCE(SUM(pi.qty_dasar),0), " +
            "COALESCE(SUM(pi.subtotal),0), COALESCE(SUM(pi.hpp_total),0), p.satuan_dasar " +
            "FROM penjualan_item pi JOIN penjualan pj ON pj.id=pi.penjualan_id " +
            "JOIN varian v ON v.id=pi.varian_id JOIN produk p ON p.id=v.produk_id " +
            "WHERE pj.void=0 AND pj.retur=0 AND pj.tanggal>=? GROUP BY v.id ORDER BY SUM(pi.subtotal) DESC",
            new String[]{String.valueOf(awalBulan())});
        try {
            while (c.moveToNext()) {
                out.add(new ModelBisnis.PenjualanVarian(c.getLong(0), c.getString(1), c.getString(2),
                    c.getLong(3), c.getLong(4), c.getLong(5), c.getString(6)));
            }
        } finally { c.close(); }
        return out;
    }

    public List<ModelBisnis.StokBaris> stok() {
        List<ModelBisnis.StokBaris> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT v.id, p.nama, v.nama_varian, p.satuan_dasar, " +
            "COALESCE((SELECT SUM(b.qty_sisa) FROM batch b WHERE b.varian_id=v.id),0), " +
            "COALESCE((SELECT SUM(b.hpp_total-b.hpp_terpakai) FROM batch b WHERE b.varian_id=v.id AND b.qty_sisa>0),0), " +
            "v.stok_minimum FROM varian v JOIN produk p ON p.id=v.produk_id " +
            "WHERE v.aktif=1 AND p.aktif=1 ORDER BY p.nama, v.id", null);
        try {
            while (c.moveToNext()) {
                out.add(new ModelBisnis.StokBaris(c.getLong(0), c.getString(1), c.getString(2),
                    c.getString(3), c.getLong(4), c.getLong(5), c.getLong(6)));
            }
        } finally { c.close(); }
        return out;
    }

    public List<ModelBisnis.Batch> batchByVarian(long varianId) {
        List<ModelBisnis.Batch> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT b.id, b.varian_id, p.nama || CASE WHEN v.nama_varian='' THEN '' ELSE ' · ' || v.nama_varian END, " +
            "b.kode_batch, b.qty_awal, b.qty_sisa, b.hpp_per_dasar, b.hpp_total, b.hpp_terpakai, " +
            "b.tanggal_masuk, b.tanggal_expiry FROM batch b " +
            "JOIN varian v ON v.id=b.varian_id JOIN produk p ON p.id=v.produk_id " +
            "WHERE b.varian_id=? AND b.qty_sisa>0 ORDER BY b.tanggal_masuk, b.id",
            new String[]{String.valueOf(varianId)});
        try {
            while (c.moveToNext()) {
                out.add(new ModelBisnis.Batch(c.getLong(0), c.getLong(1), c.getString(2), c.getString(3),
                    c.getLong(4), c.getLong(5), c.getLong(6), c.getLong(7), c.getLong(8),
                    c.getLong(9), c.getLong(10)));
            }
        } finally { c.close(); }
        return out;
    }

    public List<ModelBisnis.Bon> piutang() {
        return bonQuery("piutang");
    }

    public List<ModelBisnis.Bon> utang() {
        return bonQuery("utang");
    }

    private List<ModelBisnis.Bon> bonQuery(String arah) {
        List<ModelBisnis.Bon> out = new ArrayList<>();
        if ("piutang".equals(arah)) {
            Cursor c = db.rawQuery(
                "SELECT p.id, COALESCE(pl.nama,'Umum'), p.nomor, p.tanggal, p.total, p.dibayar " +
                "FROM penjualan p LEFT JOIN pelanggan pl ON pl.id=p.pelanggan_id " +
                "WHERE p.void=0 AND p.retur=0 AND p.total>p.dibayar ORDER BY p.tanggal", null);
            try {
                while (c.moveToNext()) out.add(new ModelBisnis.Bon(c.getLong(0), "piutang", c.getString(1),
                    c.getString(2), c.getLong(3), c.getLong(4), c.getLong(5)));
            } finally { c.close(); }
        } else {
            Cursor c = db.rawQuery(
                "SELECT p.id, COALESCE(s.nama,'Tanpa supplier'), p.nomor, p.tanggal, p.total, p.dibayar " +
                "FROM pembelian p LEFT JOIN supplier s ON s.id=p.supplier_id " +
                "WHERE p.void=0 AND p.retur=0 AND p.total>p.dibayar ORDER BY p.tanggal", null);
            try {
                while (c.moveToNext()) out.add(new ModelBisnis.Bon(c.getLong(0), "utang", c.getString(1),
                    c.getString(2), c.getLong(3), c.getLong(4), c.getLong(5)));
            } finally { c.close(); }
        }
        return out;
    }

    public List<ModelBisnis.Penjualan> penjualanTerbaru(int limit) {
        List<ModelBisnis.Penjualan> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT p.id, p.nomor, COALESCE(pl.nama,'Umum'), p.tanggal, p.total, p.dibayar, " +
            "COALESCE(d.nama,''), p.void, p.retur FROM penjualan p " +
            "LEFT JOIN pelanggan pl ON pl.id=p.pelanggan_id LEFT JOIN dompet d ON d.id=p.dompet_id " +
            "ORDER BY p.tanggal DESC, p.id DESC LIMIT " + Math.max(1, limit), null);
        try {
            while (c.moveToNext()) out.add(new ModelBisnis.Penjualan(c.getLong(0), c.getString(1),
                c.getString(2), c.getLong(3), c.getLong(4), c.getLong(5), c.getString(6),
                c.getInt(7), c.getInt(8)));
        } finally { c.close(); }
        return out;
    }

    public List<ModelBisnis.Pembelian> pembelianTerbaru(int limit) {
        List<ModelBisnis.Pembelian> out = new ArrayList<>();
        Cursor c = db.rawQuery(
            "SELECT p.id, p.nomor, COALESCE(s.nama,'Tanpa supplier'), p.tanggal, p.total, p.dibayar, " +
            "COALESCE(d.nama,''), p.void, p.retur FROM pembelian p " +
            "LEFT JOIN supplier s ON s.id=p.supplier_id LEFT JOIN dompet d ON d.id=p.dompet_id " +
            "ORDER BY p.tanggal DESC, p.id DESC LIMIT " + Math.max(1, limit), null);
        try {
            while (c.moveToNext()) out.add(new ModelBisnis.Pembelian(c.getLong(0), c.getString(1),
                c.getString(2), c.getLong(3), c.getLong(4), c.getLong(5), c.getString(6),
                c.getInt(7), c.getInt(8)));
        } finally { c.close(); }
        return out;
    }

    private long scalar(String sql) {
        return scalar(sql, null);
    }

    private long scalar(String sql, String[] args) {
        Cursor c = db.rawQuery(sql, args);
        try { return c.moveToFirst() ? c.getLong(0) : 0; } finally { c.close(); }
    }

    private long awalHari() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private long awalBulan() {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.DAY_OF_MONTH, 1);
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }
}