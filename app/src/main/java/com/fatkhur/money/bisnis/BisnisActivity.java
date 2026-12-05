package com.fatkhur.money.bisnis;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.InputType;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.print.PrintHelper;

import com.fatkhur.money.Dompet;
import com.fatkhur.money.ExportHelper;
import com.fatkhur.money.R;
import com.fatkhur.money.Util;
import com.google.mlkit.vision.barcode.BarcodeScanner;
import com.google.mlkit.vision.barcode.BarcodeScanning;
import com.google.mlkit.vision.common.InputImage;

import java.io.File;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Satu activity untuk semua layar modul bisnis, dipilih lewat EXTRA_MODE. */
public class BisnisActivity extends AppCompatActivity {

    public static final String EXTRA_MODE = "mode";
    public static final String MODE_SETUP = "setup";
    public static final String MODE_PRODUK = "produk";
    public static final String MODE_RESTOCK = "restock";
    public static final String MODE_JUAL = "jual";
    public static final String MODE_BIAYA = "biaya";
    public static final String MODE_STOK = "stok";
    public static final String MODE_BON = "bon";
    public static final String MODE_KONTAK = "kontak";
    public static final String MODE_MODAL = "modal";
    public static final String MODE_LAPORAN = "laporan";
    public static final String MODE_BACKUP = "backup";
    public static final String MODE_OPNAME = "opname";

    private BisnisRepository repo;
    private LinearLayout content;
    private String mode;

    private final List<ModelBisnis.ItemBeli> itemBeli = new ArrayList<>();
    private final List<ModelBisnis.ItemJual> itemJual = new ArrayList<>();
    private LinearLayout boxItemBeli, boxItemJual;
    private TextView totalBeli, totalJual;
    private Spinner spSupplier, spWalletBeli, spPelanggan, spWalletJual;
    private List<ModelBisnis.Supplier> suppliers = new ArrayList<>();
    private List<Dompet> wallets;
    private List<ModelBisnis.Pelanggan> pelanggan = new ArrayList<>();

    private ActivityResultLauncher<Intent> kameraLauncher;
    private Uri uriKamera;
    private EditText targetBarcode;
    private BarcodeScanner barcodeScanner;
    private boolean scanUntukBeli;

    public static Intent intent(Context ctx, String mode) {
        return new Intent(ctx, BisnisActivity.class).putExtra(EXTRA_MODE, mode);
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        repo = new BisnisRepository(this);
        try { barcodeScanner = BarcodeScanning.getClient(); } catch (Throwable ignored) { barcodeScanner = null; }
        kameraLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && uriKamera != null) {
                    prosesBarcode();
                }
            });
        mode = getIntent().getStringExtra(EXTRA_MODE);
        if (mode == null) mode = MODE_LAPORAN;
        buildShell();
        render();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        try { if (barcodeScanner != null) barcodeScanner.close(); } catch (Throwable ignored) { }
    }

    private void buildShell() {
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(getColor(R.color.background));

        LinearLayout bar = new LinearLayout(this);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
        bar.setPadding(dp(12), dp(12), dp(12), dp(4));
        ImageView back = new ImageView(this);
        back.setImageResource(R.drawable.ic_kembali);
        back.setImageTintList(ColorStateList.valueOf(getColor(R.color.on_surface)));
        back.setContentDescription("Kembali");
        back.setPadding(dp(8), dp(8), dp(8), dp(8));
        back.setOnClickListener(v -> finish());
        bar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(40)));

        TextView judul = new TextView(this);
        judul.setText(judulMode());
        judul.setTextSize(20);
        judul.setTextColor(getColor(R.color.on_surface));
        judul.setTypeface(Typeface.DEFAULT_BOLD);
        bar.addView(judul);
        root.addView(bar);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(4), dp(16), dp(100));
        scroll.addView(content);
        root.addView(scroll, new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private String judulMode() {
        switch (mode) {
            case MODE_SETUP: return "Setup Usaha";
            case MODE_PRODUK: return "Produk";
            case MODE_RESTOCK: return "Restock / Beli";
            case MODE_JUAL: return "Jual";
            case MODE_BIAYA: return "Biaya Usaha";
            case MODE_STOK: return "Stok";
            case MODE_BON: return "Piutang & Utang";
            case MODE_KONTAK: return "Pelanggan & Supplier";
            case MODE_MODAL: return "Modal & Prive";
            case MODE_BACKUP: return "Backup & Export";
            case MODE_OPNAME: return "Stok Opname";
            default: return "Laporan Bisnis";
        }
    }

    private void render() {
        content.removeAllViews();
        try {
            renderIsi();
        } catch (Throwable e) {
            content.addView(title("Gagal memuat", 20));
            content.addView(body(e.getClass().getSimpleName()
                + (e.getMessage() == null ? "" : ": " + e.getMessage())));
        }
    }

    private void renderIsi() {
        if (!repo.adaUsaha() && !MODE_SETUP.equals(mode)) {
            content.addView(body("Usaha belum disiapkan."));
            Button b = button("Mulai Setup");
            b.setOnClickListener(v -> { mode = MODE_SETUP; render(); });
            content.addView(b);
            return;
        }
        switch (mode) {
            case MODE_SETUP: renderSetup(); break;
            case MODE_PRODUK: renderProduk(); break;
            case MODE_RESTOCK: renderRestock(); break;
            case MODE_JUAL: renderJual(); break;
            case MODE_BIAYA: renderBiaya(); break;
            case MODE_STOK: renderStok(); break;
            case MODE_BON: renderBon(); break;
            case MODE_KONTAK: renderKontak(); break;
            case MODE_MODAL: renderModal(); break;
            case MODE_BACKUP: renderBackup(); break;
            case MODE_OPNAME: renderOpname(); break;
            default: renderLaporan(); break;
        }
    }

    // ===== Setup =====

    private void renderSetup() {
        content.addView(title("Siapkan usaha", 20));
        content.addView(body("Buat satu usaha dan dompet kas pertama. Stok dimulai dari nol; modal bisa disetor dari dompet pribadi setelah ini."));
        EditText nama = input("Nama usaha", InputType.TYPE_CLASS_TEXT);
        EditText dompet = input("Nama dompet kas, contoh: Kas Toko", InputType.TYPE_CLASS_TEXT);
        Button simpan = button("Buat Usaha");
        simpan.setOnClickListener(v -> {
            String n = nama.getText().toString().trim();
            String d = dompet.getText().toString().trim();
            if (n.isEmpty()) { toast("Nama usaha wajib diisi"); return; }
            try {
                repo.buatUsaha(n, d);
                toast("Usaha siap");
                finish();
            } catch (Exception e) { toast(pesan(e)); }
        });
        content.addView(nama);
        content.addView(dompet);
        content.addView(simpan);
    }

    // ===== Produk =====

    private void renderProduk() {
        Button tambah = button("+ Tambah Produk");
        tambah.setOnClickListener(v -> dialogTambahProduk());
        content.addView(tambah);

        List<ModelBisnis.Produk> produk = repo.semuaProduk();
        if (produk.isEmpty()) {
            content.addView(body("Belum ada produk. Tambahkan produk pertama."));
            return;
        }
        for (ModelBisnis.Produk p : produk) {
            LinearLayout c = card();
            c.addView(judulIkon(R.drawable.ic_biz_produk, R.color.accent, p.nama, 16));
            List<ModelBisnis.Varian> varian = repo.varianByProduk(p.id);
            c.addView(body((p.kategori.isEmpty() ? "Tanpa kategori" : p.kategori)
                + " · satuan dasar " + p.satuanDasar
                + " · " + varian.size() + " varian"));
            LinearLayout aksi = row();
            aksi.addView(small("Varian", v -> dialogVarian(p)));
            aksi.addView(small("Satuan", v -> dialogSatuan(p)));
            aksi.addView(small("Harga", v -> dialogHarga(p)));
            aksi.addView(small("Hapus", v -> new AlertDialog.Builder(this)
                .setTitle("Hapus produk?")
                .setMessage(p.nama + "\nRiwayat transaksi tetap disimpan.")
                .setPositiveButton("Hapus", (d, w) -> {
                    if (!repo.nonaktifkanProduk(p.id)) {
                        toast("Masih ada stok; kosongkan dulu");
                        return;
                    }
                    render();
                })
                .setNegativeButton("Batal", null)
                .show()));
            c.addView(aksi);
            content.addView(c);
        }
    }

    private void dialogTambahProduk() {
        LinearLayout box = form();
        EditText nama = input("Nama produk", InputType.TYPE_CLASS_TEXT);
        EditText kategori = input("Kategori, contoh: Minuman", InputType.TYPE_CLASS_TEXT);
        EditText satuan = input("Satuan dasar, contoh: pcs / kg", InputType.TYPE_CLASS_TEXT);
        EditText varian = input("Nama varian awal, contoh: Default", InputType.TYPE_CLASS_TEXT);
        EditText barcode = input("Barcode varian awal (opsional)", InputType.TYPE_CLASS_TEXT);
        LinearLayout bcRow = row();
        bcRow.addView(barcode, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bcRow.addView(smallIkon("Scan", R.drawable.ic_biz_barcode, v -> scanBarcode(barcode, false)));
        EditText harga = input("Harga jual awal", InputType.TYPE_CLASS_NUMBER);
        CheckBox punyaVarian = check("Produk punya beberapa varian");
        CheckBox expiry = check("Lacak tanggal kedaluwarsa");
        CheckBox serial = check("Wajib nomor seri per unit");
        box.addView(nama); box.addView(kategori); box.addView(satuan);
        box.addView(varian); box.addView(bcRow); box.addView(harga);
        box.addView(punyaVarian); box.addView(expiry); box.addView(serial);

        new AlertDialog.Builder(this)
            .setTitle("Tambah Produk")
            .setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    String n = nama.getText().toString().trim();
                    String s = satuan.getText().toString().trim();
                    if (n.isEmpty() || s.isEmpty()) { toast("Nama dan satuan wajib diisi"); return; }
                    repo.tambahProduk(n, kategori.getText().toString().trim(), s,
                        punyaVarian.isChecked(), serial.isChecked(), expiry.isChecked(),
                        varian.getText().toString().trim(), barcode.getText().toString().trim(), parse(harga));
                    toast("Produk ditambahkan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogVarian(ModelBisnis.Produk p) {
        List<ModelBisnis.Varian> list = repo.varianByProduk(p.id);
        String[] labels = new String[list.size()];
        for (int i = 0; i < list.size(); i++) {
            ModelBisnis.Varian v = list.get(i);
            labels[i] = (v.nama.isEmpty() ? "Default" : v.nama)
                + " · stok " + v.stok + " " + p.satuanDasar
                + (v.barcode.isEmpty() ? "" : " · " + v.barcode);
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
            .setTitle("Varian " + p.nama)
            .setPositiveButton("Tambah Varian", (d, w) -> dialogTambahVarian(p))
            .setNegativeButton("Tutup", null);
        if (list.isEmpty()) b.setMessage("Belum ada varian");
        else b.setItems(labels, (d, w) -> dialogEditVarian(list.get(w)));
        b.show();
    }

    private void dialogEditVarian(ModelBisnis.Varian v) {
        LinearLayout box = form();
        EditText barcode = input("Barcode (opsional)", InputType.TYPE_CLASS_TEXT);
        barcode.setText(v.barcode);
        LinearLayout bcRow = row();
        bcRow.addView(barcode, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bcRow.addView(smallIkon("Scan", R.drawable.ic_biz_barcode, x -> scanBarcode(barcode, false)));
        box.addView(label("Varian: " + (v.nama.isEmpty() ? "Default" : v.nama)));
        box.addView(bcRow);
        new AlertDialog.Builder(this)
            .setTitle("Atur Barcode")
            .setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    repo.setBarcodeVarian(v.id, barcode.getText().toString().trim());
                    toast("Barcode disimpan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogTambahVarian(ModelBisnis.Produk p) {
        LinearLayout box = form();
        EditText nama = input("Nama varian, contoh: Merah / XL", InputType.TYPE_CLASS_TEXT);
        EditText sku = input("SKU (opsional)", InputType.TYPE_CLASS_TEXT);
        EditText barcode = input("Barcode (opsional)", InputType.TYPE_CLASS_TEXT);
        EditText min = input("Stok minimum", InputType.TYPE_CLASS_NUMBER);
        LinearLayout bcRow = row();
        bcRow.addView(barcode, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        bcRow.addView(smallIkon("Scan", R.drawable.ic_biz_barcode, v -> scanBarcode(barcode, false)));
        box.addView(nama); box.addView(sku); box.addView(bcRow); box.addView(min);
        new AlertDialog.Builder(this)
            .setTitle("Tambah Varian")
            .setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    repo.tambahVarian(p.id, nama.getText().toString().trim(),
                        sku.getText().toString().trim(), barcode.getText().toString().trim(), parse(min));
                    toast("Varian ditambahkan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogSatuan(ModelBisnis.Produk p) {
        List<ModelBisnis.Varian> v = repo.varianByProduk(p.id);
        long vid = v.isEmpty() ? 0 : v.get(0).id;
        List<ModelBisnis.Satuan> list = repo.satuanByProduk(p.id, vid);
        StringBuilder sb = new StringBuilder();
        for (ModelBisnis.Satuan s : list) {
            sb.append("• ").append(s.nama).append(" = ").append(s.faktor).append(" ").append(p.satuanDasar).append("\n");
        }
        new AlertDialog.Builder(this)
            .setTitle("Satuan " + p.nama)
            .setMessage(sb.toString())
            .setPositiveButton("Tambah Satuan", (d, w) -> dialogTambahSatuan(p))
            .setNegativeButton("Tutup", null)
            .show();
    }

    private void dialogTambahSatuan(ModelBisnis.Produk p) {
        LinearLayout box = form();
        EditText nama = input("Nama satuan, contoh: dus / pack", InputType.TYPE_CLASS_TEXT);
        EditText faktor = input("1 satuan ini = berapa " + p.satuanDasar + "?", InputType.TYPE_CLASS_NUMBER);
        box.addView(nama); box.addView(faktor);
        new AlertDialog.Builder(this)
            .setTitle("Tambah Satuan")
            .setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long f = parse(faktor);
                    if (f <= 1) { toast("Faktor harus lebih dari 1"); return; }
                    repo.tambahSatuan(p.id, nama.getText().toString().trim(), f);
                    toast("Satuan ditambahkan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogHarga(ModelBisnis.Produk p) {
        List<ModelBisnis.Varian> varian = repo.varianByProduk(p.id);
        if (varian.isEmpty()) { toast("Belum ada varian"); return; }
        List<ModelBisnis.Satuan> satuan = repo.satuanByProduk(p.id, varian.get(0).id);
        if (satuan.isEmpty()) { toast("Belum ada satuan"); return; }

        LinearLayout box = form();
        Spinner spV = spinner();
        List<String> vn = new ArrayList<>();
        for (ModelBisnis.Varian v : varian) vn.add(v.nama.isEmpty() ? "Default" : v.nama);
        spV.setAdapter(adapter(vn));
        Spinner spS = spinner();
        List<String> sn = new ArrayList<>();
        for (ModelBisnis.Satuan s : satuan) sn.add(s.nama + " (" + s.faktor + " " + p.satuanDasar + ")");
        spS.setAdapter(adapter(sn));
        EditText harga = input("Harga jual", InputType.TYPE_CLASS_NUMBER);
        box.addView(label("Varian")); box.addView(spV);
        box.addView(label("Satuan")); box.addView(spS);
        box.addView(harga);
        new AlertDialog.Builder(this)
            .setTitle("Atur Harga")
            .setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                int vi = spV.getSelectedItemPosition();
                int si = spS.getSelectedItemPosition();
                if (vi < 0 || vi >= varian.size() || si < 0 || si >= satuan.size()) return;
                repo.setHarga(varian.get(vi).id, satuan.get(si).id, parse(harga));
                toast("Harga disimpan");
                render();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    // ===== Restock =====

    private void renderRestock() {
        wallets = repo.helper().semuaDompetUsaha();
        suppliers = repo.semuaSupplier();

        LinearLayout c = card();
        c.addView(judulIkon(R.drawable.ic_biz_restock, R.color.primary_light, "Pembelian / Restock", 18));
        spSupplier = spinner();
        c.addView(label("Supplier")); c.addView(spSupplier);
        c.addView(small("+ Supplier baru", v -> dialogSupplier(true)));
        spWalletBeli = spinner();
        c.addView(label("Dompet usaha")); c.addView(spWalletBeli);
        c.addView(small("+ Dompet baru", v -> dialogDompetUsaha()));
        Button tambah = button("+ Tambah Item");
        tambah.setOnClickListener(v -> pilihVarian(true));
        c.addView(tambah);
        Button scan = button("Scan Barcode");
        ikonTombol(scan, R.drawable.ic_biz_barcode);
        scan.setOnClickListener(v -> scanBarcode(null, true));
        c.addView(scan);
        Button produkBaru = button("+ Tambah Produk Baru");
        produkBaru.setOnClickListener(v -> dialogTambahProduk());
        c.addView(produkBaru);
        boxItemBeli = new LinearLayout(this);
        boxItemBeli.setOrientation(LinearLayout.VERTICAL);
        c.addView(boxItemBeli);
        totalBeli = body("");
        c.addView(totalBeli);
        EditText dibayar = input("Dibayar sekarang (0 = utang penuh)", InputType.TYPE_CLASS_NUMBER);
        EditText catatan = input("Catatan (opsional)", InputType.TYPE_CLASS_TEXT);
        c.addView(dibayar); c.addView(catatan);
        Button simpan = button("Simpan Restock");
        simpan.setOnClickListener(v -> {
            try {
                int si = spSupplier.getSelectedItemPosition();
                long supplierId = si <= 0 ? 0 : suppliers.get(si - 1).id;
                int wi = spWalletBeli.getSelectedItemPosition();
                if (wi < 0 || wi >= wallets.size()) { toast("Tambah dompet usaha dulu"); return; }
                long total = totalItemBeli();
                long bayar = parse(dibayar);
                if (bayar > total) { toast("Pembayaran melebihi total"); return; }
                repo.restock(supplierId, wallets.get(wi).id, bayar,
                    catatan.getText().toString().trim(), new ArrayList<>(itemBeli));
                itemBeli.clear();
                toast("Restock tersimpan");
                render();
            } catch (Exception e) { toast(pesan(e)); }
        });
        c.addView(simpan);
        content.addView(c);
        isiSupplier();
        isiWallet(spWalletBeli);
        renderItemBeli();
    }

    private void isiSupplier() {
        List<String> labels = new ArrayList<>();
        labels.add("Tanpa supplier");
        for (ModelBisnis.Supplier s : suppliers) labels.add(s.nama);
        spSupplier.setAdapter(adapter(labels));
    }

    private void isiWallet(Spinner sp) {
        List<String> labels = new ArrayList<>();
        for (Dompet d : wallets) labels.add(d.nama + " · " + Util.rupiah(repo.helper().saldoDompet(d)));
        sp.setAdapter(adapter(labels));
    }

    private long totalItemBeli() {
        long t = 0;
        for (ModelBisnis.ItemBeli i : itemBeli) t += i.subtotal;
        return t;
    }

    private void renderItemBeli() {
        if (boxItemBeli == null) return;
        boxItemBeli.removeAllViews();
        for (int i = 0; i < itemBeli.size(); i++) {
            ModelBisnis.ItemBeli it = itemBeli.get(i);
            final int pos = i;
            LinearLayout r = row();
            TextView t = body(it.varianNama + " · " + it.qty + " " + it.satuanNama
                + " × " + Util.rupiah(it.hargaSatuan) + " = " + Util.rupiah(it.subtotal));
            t.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(t);
            r.addView(small("Hapus", v -> { itemBeli.remove(pos); renderItemBeli(); }));
            boxItemBeli.addView(r);
        }
        if (totalBeli != null) totalBeli.setText("Total: " + Util.rupiah(totalItemBeli()));
    }

    private void pilihVarian(boolean beli) {
        List<ModelBisnis.Varian> varian = repo.semuaVarian();
        if (varian.isEmpty()) {
            new AlertDialog.Builder(this)
                .setTitle("Belum ada produk")
                .setMessage("Tambahkan produk dan varian dulu, lalu ulangi tambah item.")
                .setPositiveButton("Tambah Produk", (d, w) -> dialogTambahProduk())
                .setNegativeButton("Batal", null)
                .show();
            return;
        }
        String[] labels = new String[varian.size()];
        for (int i = 0; i < varian.size(); i++) {
            ModelBisnis.Varian v = varian.get(i);
            labels[i] = v.label() + " · stok " + v.stok + " " + v.satuanDasar;
        }
        new AlertDialog.Builder(this)
            .setTitle("Pilih Produk / Varian")
            .setItems(labels, (d, w) -> {
                ModelBisnis.Varian v = varian.get(w);
                if (beli) dialogItemBeli(v);
                else if (v.wajibSerial) dialogItemJualSerial(v);
                else dialogItemJual(v);
            })
            .setPositiveButton("+ Produk Baru", (d, w) -> dialogTambahProduk())
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogItemBeli(ModelBisnis.Varian varian) {
        List<ModelBisnis.Satuan> satuan = repo.satuanByProduk(varian.produkId, varian.id);
        if (satuan.isEmpty()) { toast("Produk belum punya satuan"); return; }
        LinearLayout box = form();
        box.addView(label(varian.label()));
        Spinner spS = spinner();
        List<String> sn = new ArrayList<>();
        for (ModelBisnis.Satuan s : satuan) sn.add(s.nama + " (" + s.faktor + " " + varian.satuanDasar + ")");
        spS.setAdapter(adapter(sn));
        EditText qty = input("Qty", InputType.TYPE_CLASS_NUMBER);
        EditText harga = input("Harga beli per satuan", InputType.TYPE_CLASS_NUMBER);
        EditText expiryHari = input("Kedaluwarsa (hari, 0 = tidak ada)", InputType.TYPE_CLASS_NUMBER);
        EditText batch = input("Kode batch (opsional)", InputType.TYPE_CLASS_TEXT);
        box.addView(label("Satuan")); box.addView(spS);
        box.addView(qty); box.addView(harga); box.addView(expiryHari); box.addView(batch);

        EditText serialText = null;
        if (varian.wajibSerial) {
            serialText = input("Nomor seri, satu per baris (sesuai qty dasar)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            serialText.setSingleLine(false);
            serialText.setMinLines(3);
            box.addView(label("Nomor seri wajib"));
            box.addView(serialText);
        }

        final EditText serialField = serialText;
        new AlertDialog.Builder(this)
            .setTitle("Item Restock")
            .setView(box)
            .setPositiveButton("Tambah", (d, w) -> {
                int si = spS.getSelectedItemPosition();
                if (si < 0 || si >= satuan.size()) return;
                long q = parse(qty);
                long h = parse(harga);
                if (q <= 0 || h < 0) { toast("Qty/harga tidak valid"); return; }
                long exp = 0;
                long hari = parse(expiryHari);
                if (hari > 0) exp = System.currentTimeMillis() + hari * 24L * 60L * 60L * 1000L;
                ModelBisnis.Satuan s = satuan.get(si);
                List<String> serials = new ArrayList<>();
                if (varian.wajibSerial) {
                    for (String line : serialField.getText().toString().split("\\R")) {
                        String n = line.trim();
                        if (!n.isEmpty()) serials.add(n);
                    }
                    long butuh = q * s.faktor;
                    if (serials.size() != butuh) {
                        toast("Jumlah nomor seri harus " + butuh);
                        return;
                    }
                }
                ModelBisnis.ItemBeli item = new ModelBisnis.ItemBeli(varian.id, s.id, varian.label(),
                    s.nama, q, s.faktor, h, exp, batch.getText().toString().trim());
                item.serials.addAll(serials);
                itemBeli.add(item);
                renderItemBeli();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    // ===== Jual =====

    private void renderJual() {
        wallets = repo.helper().semuaDompetUsaha();
        pelanggan = repo.semuaPelanggan();

        LinearLayout c = card();
        c.addView(judulIkon(R.drawable.ic_biz_jual, R.color.accent, "Penjualan", 18));
        spPelanggan = spinner();
        c.addView(label("Pelanggan")); c.addView(spPelanggan);
        c.addView(small("+ Pelanggan baru", v -> dialogPelanggan(true)));
        spWalletJual = spinner();
        c.addView(label("Dompet usaha")); c.addView(spWalletJual);
        Button tambah = button("+ Tambah Item");
        tambah.setOnClickListener(v -> pilihVarian(false));
        c.addView(tambah);
        Button scan = button("Scan Barcode");
        ikonTombol(scan, R.drawable.ic_biz_barcode);
        scan.setOnClickListener(v -> scanBarcode(null, false));
        c.addView(scan);
        Button produkBaru = button("+ Tambah Produk Baru");
        produkBaru.setOnClickListener(v -> dialogTambahProduk());
        c.addView(produkBaru);
        boxItemJual = new LinearLayout(this);
        boxItemJual.setOrientation(LinearLayout.VERTICAL);
        c.addView(boxItemJual);
        totalJual = body("");
        c.addView(totalJual);
        EditText dibayar = input("Dibayar sekarang (0 = bon penuh)", InputType.TYPE_CLASS_NUMBER);
        EditText catatan = input("Catatan (opsional)", InputType.TYPE_CLASS_TEXT);
        c.addView(dibayar); c.addView(catatan);
        Button simpan = button("Simpan Penjualan");
        simpan.setOnClickListener(v -> {
            try {
                int pi = spPelanggan.getSelectedItemPosition();
                long pelangganId = pi <= 0 ? 0 : pelanggan.get(pi - 1).id;
                int wi = spWalletJual.getSelectedItemPosition();
                if (wi < 0 || wi >= wallets.size()) { toast("Tambah dompet usaha dulu"); return; }
                long total = totalItemJual();
                long bayar = parse(dibayar);
                if (bayar > total) { toast("Pembayaran melebihi total"); return; }
                repo.jual(pelangganId, wallets.get(wi).id, bayar,
                    catatan.getText().toString().trim(), new ArrayList<>(itemJual));
                itemJual.clear();
                toast("Penjualan tersimpan");
                render();
            } catch (Exception e) { toast(pesan(e)); }
        });
        c.addView(simpan);
        content.addView(c);

        List<String> labels = new ArrayList<>();
        labels.add("Umum");
        for (ModelBisnis.Pelanggan p : pelanggan) labels.add(p.nama);
        spPelanggan.setAdapter(adapter(labels));
        isiWallet(spWalletJual);
        renderItemJual();
    }

    private long totalItemJual() {
        long t = 0;
        for (ModelBisnis.ItemJual i : itemJual) t += i.subtotal;
        return t;
    }

    private void renderItemJual() {
        if (boxItemJual == null) return;
        boxItemJual.removeAllViews();
        for (int i = 0; i < itemJual.size(); i++) {
            ModelBisnis.ItemJual it = itemJual.get(i);
            final int pos = i;
            LinearLayout r = row();
            TextView t = body(it.varianNama + " · " + it.qty + " " + it.satuanNama
                + " × " + Util.rupiah(it.hargaSatuan) + " = " + Util.rupiah(it.subtotal));
            t.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
            r.addView(t);
            r.addView(small("Hapus", v -> { itemJual.remove(pos); renderItemJual(); }));
            boxItemJual.addView(r);
        }
        if (totalJual != null) totalJual.setText("Total: " + Util.rupiah(totalItemJual()));
    }

    private void dialogItemJual(ModelBisnis.Varian varian) {
        List<ModelBisnis.Satuan> satuan = repo.satuanByProduk(varian.produkId, varian.id);
        if (satuan.isEmpty()) { toast("Produk belum punya satuan"); return; }
        LinearLayout box = form();
        box.addView(label(varian.label() + " · stok " + varian.stok));
        Spinner spS = spinner();
        List<String> sn = new ArrayList<>();
        for (ModelBisnis.Satuan s : satuan) sn.add(s.nama + " (" + s.faktor + " " + varian.satuanDasar + ")");
        spS.setAdapter(adapter(sn));
        EditText qty = input("Qty", InputType.TYPE_CLASS_NUMBER);
        EditText harga = input("Harga jual per satuan", InputType.TYPE_CLASS_NUMBER);
        box.addView(label("Satuan")); box.addView(spS);
        box.addView(qty); box.addView(harga);

        final long[] hargaAwal = {0};
        spS.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                if (position >= 0 && position < satuan.size()) {
                    hargaAwal[0] = repo.hargaJual(varian.id, satuan.get(position).id);
                    harga.setText(String.valueOf(hargaAwal[0]));
                }
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) { }
        });

        new AlertDialog.Builder(this)
            .setTitle("Item Penjualan")
            .setView(box)
            .setPositiveButton("Tambah", (d, w) -> {
                int si = spS.getSelectedItemPosition();
                if (si < 0 || si >= satuan.size()) return;
                long q = parse(qty);
                long h = parse(harga);
                if (q <= 0 || h < 0) { toast("Qty/harga tidak valid"); return; }
                ModelBisnis.Satuan s = satuan.get(si);
                itemJual.add(new ModelBisnis.ItemJual(varian.id, s.id, varian.label(),
                    s.nama, q, s.faktor, h));
                renderItemJual();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogItemJualSerial(ModelBisnis.Varian varian) {
        List<ModelBisnis.Serial> serials = repo.serialTersedia(varian.id);
        if (serials.isEmpty()) {
            toast("Tidak ada nomor seri tersedia");
            return;
        }
        String[] labels = new String[serials.size()];
        for (int i = 0; i < serials.size(); i++) {
            labels[i] = serials.get(i).nomor + " · batch " + serials.get(i).batchId;
        }
        boolean[] checked = new boolean[serials.size()];
        new AlertDialog.Builder(this)
            .setTitle("Pilih Nomor Seri")
            .setMultiChoiceItems(labels, checked, (d, which, isChecked) -> checked[which] = isChecked)
            .setPositiveButton("Tambah", (d, w) -> {
                List<Long> ids = new ArrayList<>();
                for (int i = 0; i < checked.length; i++) if (checked[i]) ids.add(serials.get(i).id);
                if (ids.isEmpty()) { toast("Pilih minimal satu nomor seri"); return; }
                List<ModelBisnis.Satuan> satuan = repo.satuanByProduk(varian.produkId, varian.id);
                ModelBisnis.Satuan dasar = null;
                for (ModelBisnis.Satuan s : satuan) if (s.dasar) { dasar = s; break; }
                if (dasar == null && !satuan.isEmpty()) dasar = satuan.get(0);
                if (dasar == null) { toast("Satuan dasar belum ada"); return; }
                long harga = repo.hargaJual(varian.id, dasar.id);
                if (harga <= 0) { toast("Atur harga jual satuan dasar dulu"); return; }
                ModelBisnis.ItemJual item = new ModelBisnis.ItemJual(varian.id, dasar.id,
                    varian.label(), dasar.nama, ids.size(), 1, harga);
                item.serialIds.addAll(ids);
                itemJual.add(item);
                renderItemJual();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    // ===== Barcode =====

    private void scanBarcode(EditText target, boolean untukBeli) {
        if (barcodeScanner == null) { toast("Scanner barcode tidak tersedia"); return; }
        targetBarcode = target;
        scanUntukBeli = untukBeli;
        try {
            File dir = new File(getCacheDir(), "kamera");
            dir.mkdirs();
            File f = File.createTempFile("barcode_", ".jpg", dir);
            uriKamera = FileProvider.getUriForFile(this, "com.fatkhur.money.files", f);
            Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            i.putExtra(MediaStore.EXTRA_OUTPUT, uriKamera);
            i.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION | Intent.FLAG_GRANT_READ_URI_PERMISSION);
            kameraLauncher.launch(i);
        } catch (Exception e) {
            toast("Kamera gagal dibuka");
        }
    }

    private void prosesBarcode() {
        try {
            Bitmap bmp = muatBitmap(uriKamera);
            if (bmp == null) { toast("Foto gagal dimuat"); return; }
            barcodeScanner.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener(list -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (list.isEmpty() || list.get(0).getRawValue() == null) {
                        toast("Barcode tidak terbaca");
                        return;
                    }
                    String kode = list.get(0).getRawValue();
                    if (targetBarcode != null) {
                        targetBarcode.setText(kode);
                        return;
                    }
                    ModelBisnis.Varian v = repo.varianByBarcode(kode);
                    if (v == null) {
                        toast("Produk dengan barcode itu tidak ditemukan");
                        return;
                    }
                    if (scanUntukBeli) dialogItemBeli(v);
                    else if (v.wajibSerial) dialogItemJualSerial(v);
                    else dialogItemJual(v);
                })
                .addOnFailureListener(e -> toast("Scan barcode gagal"));
        } catch (Exception e) {
            toast("Foto gagal diproses");
        }
    }

    private Bitmap muatBitmap(Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        int sample = 1;
        while (o.outWidth / sample > 1600 || o.outHeight / sample > 1600) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in, null, o2);
        }
    }

    // ===== Biaya =====

    private void renderBiaya() {
        wallets = repo.helper().semuaDompetUsaha();
        LinearLayout c = card();
        c.addView(judulIkon(R.drawable.ic_biz_biaya, R.color.expense, "Biaya Operasional", 18));
        Spinner sp = spinner();
        List<String> labels = new ArrayList<>();
        for (Dompet d : wallets) labels.add(d.nama + " · " + Util.rupiah(repo.helper().saldoDompet(d)));
        sp.setAdapter(adapter(labels));
        c.addView(label("Dompet usaha")); c.addView(sp);
        EditText kategori = input("Kategori, contoh: Sewa / Listrik / Gaji", InputType.TYPE_CLASS_TEXT);
        EditText nominal = input("Nominal", InputType.TYPE_CLASS_NUMBER);
        EditText catatan = input("Catatan (opsional)", InputType.TYPE_CLASS_TEXT);
        c.addView(kategori); c.addView(nominal); c.addView(catatan);
        Button simpan = button("Simpan Biaya");
        simpan.setOnClickListener(v -> {
            try {
                int wi = sp.getSelectedItemPosition();
                if (wi < 0 || wi >= wallets.size()) { toast("Tambah dompet usaha dulu"); return; }
                repo.tambahBiaya(wallets.get(wi).id, parse(nominal),
                    kategori.getText().toString().trim(), catatan.getText().toString().trim());
                toast("Biaya tersimpan");
                render();
            } catch (Exception e) { toast(pesan(e)); }
        });
        c.addView(simpan);
        content.addView(c);
    }

    // ===== Stok =====

    private void renderStok() {
        List<ModelBisnis.StokBaris> stok = repo.stok();
        if (stok.isEmpty()) { content.addView(body("Belum ada produk/stok.")); return; }
        for (ModelBisnis.StokBaris s : stok) {
            LinearLayout c = card();
            c.setClickable(true);
            c.setOnClickListener(v -> dialogBatch(s));
            c.addView(judulIkon(R.drawable.ic_biz_stok, R.color.primary_light, s.produkNama + (s.varianNama.isEmpty() ? "" : " · " + s.varianNama), 16));
            c.addView(body("Stok " + s.qty + " " + s.satuan + " · nilai " + Util.rupiah(s.nilai)));
            if (s.rendah()) c.addView(barisPeringatan("Stok menipis · minimum " + s.stokMinimum));
            content.addView(c);
        }
    }

    private void dialogBatch(ModelBisnis.StokBaris s) {
        List<ModelBisnis.Batch> list = repo.batchByVarian(s.varianId);
        StringBuilder sb = new StringBuilder();
        SimpleDateFormat f = new SimpleDateFormat("d MMM yyyy", new Locale("id", "ID"));
        for (ModelBisnis.Batch b : list) {
            sb.append("• sisa ").append(b.qtySisa).append(" ").append(s.satuan)
              .append(" · HPP ").append(Util.rupiah(b.hppPerDasar))
              .append(" · ").append(f.format(new Date(b.tanggalMasuk)));
            if (b.kode.isEmpty() == false) sb.append(" · batch ").append(b.kode);
            if (b.tanggalExpiry > 0) sb.append(" · exp ").append(f.format(new Date(b.tanggalExpiry)));
            sb.append("\n");
        }
        new AlertDialog.Builder(this)
            .setTitle(s.produkNama)
            .setMessage(sb.length() == 0 ? "Tidak ada batch" : sb.toString())
            .setPositiveButton("Tutup", null)
            .show();
    }

    // ===== Bon =====

    private void renderBon() {
        content.addView(seksi(R.drawable.ic_biz_bon, R.color.accent, "Piutang Pelanggan"));
        List<ModelBisnis.Bon> piutang = repo.piutang();
        if (piutang.isEmpty()) content.addView(body("Tidak ada piutang."));
        for (ModelBisnis.Bon b : piutang) {
            LinearLayout c = card();
            c.addView(title(b.nama + " · " + Util.rupiah(b.sisa()), 15));
            c.addView(body(b.nomor + " · total " + Util.rupiah(b.total) + " · dibayar " + Util.rupiah(b.dibayar)));
            c.addView(small("Bayar piutang", v -> dialogBayar(b, true)));
            content.addView(c);
        }

        content.addView(seksi(R.drawable.ic_biz_bon, R.color.expense, "Utang Supplier"));
        List<ModelBisnis.Bon> utang = repo.utang();
        if (utang.isEmpty()) content.addView(body("Tidak ada utang."));
        for (ModelBisnis.Bon b : utang) {
            LinearLayout c = card();
            c.addView(title(b.nama + " · " + Util.rupiah(b.sisa()), 15));
            c.addView(body(b.nomor + " · total " + Util.rupiah(b.total) + " · dibayar " + Util.rupiah(b.dibayar)));
            c.addView(small("Bayar utang", v -> dialogBayar(b, false)));
            content.addView(c);
        }
    }

    private void dialogBayar(ModelBisnis.Bon bon, boolean piutang) {
        wallets = repo.helper().semuaDompetUsaha();
        LinearLayout box = form();
        Spinner sp = spinner();
        List<String> labels = new ArrayList<>();
        for (Dompet d : wallets) labels.add(d.nama + " · " + Util.rupiah(repo.helper().saldoDompet(d)));
        sp.setAdapter(adapter(labels));
        EditText nominal = input("Nominal bayar", InputType.TYPE_CLASS_NUMBER);
        nominal.setText(String.valueOf(bon.sisa()));
        EditText catatan = input("Catatan (opsional)", InputType.TYPE_CLASS_TEXT);
        box.addView(label("Dompet usaha")); box.addView(sp);
        box.addView(nominal); box.addView(catatan);
        new AlertDialog.Builder(this)
            .setTitle((piutang ? "Bayar Piutang · " : "Bayar Utang · ") + bon.nama)
            .setView(box)
            .setPositiveButton("Bayar", (d, w) -> {
                try {
                    int wi = sp.getSelectedItemPosition();
                    if (wi < 0 || wi >= wallets.size()) { toast("Tambah dompet usaha dulu"); return; }
                    if (piutang) repo.bayarPiutang(bon.id, parse(nominal), wallets.get(wi).id, catatan.getText().toString().trim());
                    else repo.bayarUtang(bon.id, parse(nominal), wallets.get(wi).id, catatan.getText().toString().trim());
                    toast("Pembayaran tersimpan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    // ===== Kontak =====

    private void renderKontak() {
        content.addView(seksi(R.drawable.ic_biz_kontak, R.color.accent, "Pelanggan"));
        content.addView(small("+ Pelanggan", v -> dialogPelanggan(false)));
        for (ModelBisnis.Pelanggan p : repo.semuaPelanggan()) {
            LinearLayout c = card();
            c.addView(title(p.nama, 15));
            if (!p.telepon.isEmpty()) c.addView(barisIkon(R.drawable.ic_biz_telepon, p.telepon));
            content.addView(c);
        }
        content.addView(seksi(R.drawable.ic_biz_kontak, R.color.primary_light, "Supplier"));
        content.addView(small("+ Supplier", v -> dialogSupplier(false)));
        for (ModelBisnis.Supplier s : repo.semuaSupplier()) {
            LinearLayout c = card();
            c.addView(title(s.nama, 15));
            if (!s.telepon.isEmpty()) c.addView(barisIkon(R.drawable.ic_biz_telepon, s.telepon));
            content.addView(c);
        }
    }

    private void dialogPelanggan(boolean dariJual) {
        LinearLayout box = form();
        EditText nama = input("Nama pelanggan", InputType.TYPE_CLASS_TEXT);
        EditText telepon = input("Telepon (opsional)", InputType.TYPE_CLASS_PHONE);
        EditText catatan = input("Catatan (opsional)", InputType.TYPE_CLASS_TEXT);
        box.addView(nama); box.addView(telepon); box.addView(catatan);
        new AlertDialog.Builder(this)
            .setTitle("Tambah Pelanggan")
            .setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    String n = nama.getText().toString().trim();
                    if (n.isEmpty()) { toast("Nama wajib diisi"); return; }
                    repo.tambahPelanggan(n, telepon.getText().toString().trim(), catatan.getText().toString().trim());
                    toast("Pelanggan ditambahkan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogSupplier(boolean dariRestock) {
        LinearLayout box = form();
        EditText nama = input("Nama supplier", InputType.TYPE_CLASS_TEXT);
        EditText telepon = input("Telepon (opsional)", InputType.TYPE_CLASS_PHONE);
        EditText catatan = input("Catatan (opsional)", InputType.TYPE_CLASS_TEXT);
        box.addView(nama); box.addView(telepon); box.addView(catatan);
        new AlertDialog.Builder(this)
            .setTitle("Tambah Supplier")
            .setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    String n = nama.getText().toString().trim();
                    if (n.isEmpty()) { toast("Nama wajib diisi"); return; }
                    repo.tambahSupplier(n, telepon.getText().toString().trim(), catatan.getText().toString().trim());
                    toast("Supplier ditambahkan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogDompetUsaha() {
        EditText nama = input("Nama dompet, contoh: Kas Toko / Bank", InputType.TYPE_CLASS_TEXT);
        new AlertDialog.Builder(this)
            .setTitle("Tambah Dompet Usaha")
            .setView(nama)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    String n = nama.getText().toString().trim();
                    if (n.isEmpty()) { toast("Nama wajib diisi"); return; }
                    repo.tambahDompetUsaha(n);
                    toast("Dompet ditambahkan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    // ===== Modal & prive =====

    private void renderModal() {
        List<Dompet> pribadi = repo.helper().semuaDompet();
        List<Dompet> usaha = repo.helper().semuaDompetUsaha();
        if (pribadi.isEmpty() || usaha.isEmpty()) {
            content.addView(body("Butuh dompet pribadi dan dompet usaha."));
            return;
        }
        LinearLayout c = card();
        c.addView(judulIkon(R.drawable.ic_biz_modal, R.color.accent, "Modal & Prive", 18));
        Spinner spP = spinner();
        List<String> lp = new ArrayList<>();
        for (Dompet d : pribadi) lp.add(d.nama + " · " + Util.rupiah(repo.helper().saldoDompet(d)));
        spP.setAdapter(adapter(lp));
        Spinner spU = spinner();
        List<String> lu = new ArrayList<>();
        for (Dompet d : usaha) lu.add(d.nama + " · " + Util.rupiah(repo.helper().saldoDompet(d)));
        spU.setAdapter(adapter(lu));
        EditText nominal = input("Nominal", InputType.TYPE_CLASS_NUMBER);
        EditText ket = input("Keterangan (opsional)", InputType.TYPE_CLASS_TEXT);
        c.addView(label("Dompet pribadi")); c.addView(spP);
        c.addView(label("Dompet usaha")); c.addView(spU);
        c.addView(nominal); c.addView(ket);

        Button modal = button("Setor Modal (pribadi ke usaha)");
        modal.setOnClickListener(v -> {
            try {
                int pi = spP.getSelectedItemPosition(), ui = spU.getSelectedItemPosition();
                if (pi < 0 || ui < 0) return;
                repo.transferModal(pribadi.get(pi).id, usaha.get(ui).id, parse(nominal), ket.getText().toString().trim());
                toast("Modal disetor");
                render();
            } catch (Exception e) { toast(pesan(e)); }
        });
        Button prive = button("Tarik Prive (usaha ke pribadi)");
        prive.setOnClickListener(v -> {
            try {
                int pi = spP.getSelectedItemPosition(), ui = spU.getSelectedItemPosition();
                if (pi < 0 || ui < 0) return;
                repo.transferPrive(usaha.get(ui).id, pribadi.get(pi).id, parse(nominal), ket.getText().toString().trim());
                toast("Prive ditarik");
                render();
            } catch (Exception e) { toast(pesan(e)); }
        });
        c.addView(modal); c.addView(prive);
        content.addView(c);
    }

    // ===== Backup =====

    private void renderBackup() {
        LinearLayout c = card();
        c.addView(judulIkon(R.drawable.ic_unduh, R.color.primary_light, "Backup & Export", 18));
        c.addView(body("Backup lengkap menyimpan seluruh database (pribadi + bisnis) ke satu file .db. Export bisnis hanya berisi ringkasan, stok, penjualan, dan pembelian untuk arsip."));
        Button full = button("Backup Lengkap (.db)");
        full.setOnClickListener(v -> ExportHelper.backupLengkap(this));
        Button exp = button("Export Bisnis (.json)");
        exp.setOnClickListener(v -> ExportHelper.exportBisnis(this));
        Button restore = button("Restore Lengkap (.db)");
        restore.setOnClickListener(v -> konfirmasiRestore());
        c.addView(full); c.addView(exp); c.addView(restore);
        content.addView(c);
    }

    private void konfirmasiRestore() {
        new AlertDialog.Builder(this)
            .setTitle("Restore backup lengkap?")
            .setMessage("Seluruh data pribadi dan bisnis akan diganti dengan isi file backup. Aplikasi akan dibuka ulang.")
            .setPositiveButton("Pilih File", (d, w) -> ExportHelper.restoreLengkap(this))
            .setNegativeButton("Batal", null)
            .show();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        if (requestCode == ExportHelper.REQ_BIZ_JSON) {
            ExportHelper.tulisBisnis(this, data.getData());
        } else if (requestCode == ExportHelper.REQ_FULL_BACKUP) {
            ExportHelper.tulisBackupLengkap(this, data.getData());
        } else if (requestCode == ExportHelper.REQ_FULL_RESTORE) {
            ExportHelper.bacaBackupLengkap(this, data.getData());
        }
    }

    // ===== Laporan =====

    private void renderLaporan() {
        ModelBisnis.Ringkasan r = repo.ringkasan();
        LinearLayout c = card();
        c.addView(judulIkon(R.drawable.ic_biz_laba, R.color.income, "Ringkasan " + repo.namaUsaha(), 18));
        c.addView(body("Kas usaha: " + Util.rupiah(r.kas)
            + "\nNilai stok: " + Util.rupiah(r.nilaiStok)
            + "\nPiutang: " + Util.rupiah(r.piutang)
            + "\nUtang: " + Util.rupiah(r.utang)
            + "\n\nPenjualan hari ini: " + Util.rupiah(r.penjualanHariIni)
            + "\nPenjualan bulan ini: " + Util.rupiah(r.penjualanBulanIni)
            + "\nLaba kotor bulan ini: " + Util.rupiah(r.labaKotorBulanIni)
            + "\nLaba bersih bulan ini: " + Util.rupiah(r.labaBersihBulanIni)
            + "\nArus kas bulan ini: " + Util.rupiah(r.arusKasBulanIni)
            + "\n\nModal disetor: " + Util.rupiah(r.modalDisetor)
            + "\nPrive: " + Util.rupiah(r.prive)
            + "\nAset bersih usaha: " + Util.rupiah(r.asetBersih)));
        content.addView(c);

        content.addView(seksi(R.drawable.ic_biz_produk, R.color.accent, "Penjualan per Produk (bulan ini)"));
        List<ModelBisnis.PenjualanVarian> perVarian = repo.penjualanPerVarianBulanIni();
        if (perVarian.isEmpty()) content.addView(body("Belum ada penjualan bulan ini."));
        for (ModelBisnis.PenjualanVarian pv : perVarian) {
            LinearLayout cc = card();
            cc.addView(title(pv.produkNama + (pv.varianNama.isEmpty() ? "" : " · " + pv.varianNama), 14));
            cc.addView(body("Terjual " + pv.qtyDasar + " " + pv.satuanDasar + " · omzet " + Util.rupiah(pv.omzet)
                + " · HPP " + Util.rupiah(pv.hpp) + " · laba kotor " + Util.rupiah(pv.labaKotor())));
            content.addView(cc);
        }

        content.addView(seksi(R.drawable.ic_biz_struk, R.color.primary_light, "Penjualan Terbaru"));
        List<ModelBisnis.Penjualan> jual = repo.penjualanTerbaru(10);
        if (jual.isEmpty()) content.addView(body("Belum ada penjualan."));
        for (ModelBisnis.Penjualan p : jual) {
            LinearLayout cc = card();
            cc.addView(title(p.nomor + " · " + p.pelangganNama, 14));
            cc.addView(body("Total " + Util.rupiah(p.total) + " · dibayar " + Util.rupiah(p.dibayar)
                + " · sisa " + Util.rupiah(p.sisa())
                + (p.voided ? " · DIBATALKAN" : "") + (p.retur ? " · DIRETUR" : "")));
            LinearLayout aksi = row();
            if (!p.voided) aksi.addView(smallIkon("Struk", R.drawable.ic_biz_struk, v -> tampilkanStruk(p.id)));
            if (!p.voided && !p.retur) {
                aksi.addView(smallIkon("Retur", R.drawable.ic_biz_retur, v -> konfirmasiReturJual(p)));
                aksi.addView(small("Batalkan", v -> konfirmasiVoid(true, p.id, "Penjualan " + p.nomor)));
            }
            cc.addView(aksi);
            content.addView(cc);
        }

        content.addView(seksi(R.drawable.ic_biz_restock, R.color.warning, "Pembelian Terbaru"));
        List<ModelBisnis.Pembelian> beli = repo.pembelianTerbaru(10);
        if (beli.isEmpty()) content.addView(body("Belum ada pembelian."));
        for (ModelBisnis.Pembelian p : beli) {
            LinearLayout cc = card();
            cc.addView(title(p.nomor + " · " + p.supplierNama, 14));
            cc.addView(body("Total " + Util.rupiah(p.total) + " · dibayar " + Util.rupiah(p.dibayar)
                + " · sisa " + Util.rupiah(p.sisa())
                + (p.voided ? " · DIBATALKAN" : "") + (p.retur ? " · DIRETUR" : "")));
            if (!p.voided && !p.retur) {
                LinearLayout aksi = row();
                aksi.addView(smallIkon("Retur", R.drawable.ic_biz_retur, v -> konfirmasiReturBeli(p)));
                aksi.addView(small("Batalkan", v -> konfirmasiVoid(false, p.id, "Pembelian " + p.nomor)));
                cc.addView(aksi);
            }
            content.addView(cc);
        }
    }

    private void konfirmasiReturJual(ModelBisnis.Penjualan p) {
        new AlertDialog.Builder(this)
            .setTitle("Retur penjualan " + p.nomor + "?")
            .setMessage("Stok dikembalikan. Dana yang sudah dibayar " + Util.rupiah(p.dibayar)
                + " dikembalikan ke dompet asal; sisa piutang dibatalkan.")
            .setPositiveButton("Retur", (d, w) -> {
                try {
                    repo.returPenjualan(p.id, "Retur penjualan");
                    toast("Retur penjualan tersimpan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void konfirmasiReturBeli(ModelBisnis.Pembelian p) {
        new AlertDialog.Builder(this)
            .setTitle("Retur pembelian " + p.nomor + "?")
            .setMessage("Barang dikembalikan ke supplier. Dana yang sudah dibayar " + Util.rupiah(p.dibayar)
                + " diterima kembali ke dompet asal; sisa utang dibatalkan. Hanya bisa jika stok belum terjual.")
            .setPositiveButton("Retur", (d, w) -> {
                try {
                    repo.returPembelian(p.id, "Retur pembelian");
                    toast("Retur pembelian tersimpan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void tampilkanStruk(long id) {
        ModelBisnis.PenjualanDetail d = repo.detailPenjualan(id);
        if (d == null || d.penjualan == null) { toast("Data penjualan tidak ditemukan"); return; }
        SimpleDateFormat f = new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault());
        StringBuilder sb = new StringBuilder();
        sb.append(repo.namaUsaha()).append("\n");
        sb.append(d.penjualan.nomor).append("\n");
        sb.append(f.format(new Date(d.penjualan.tanggal))).append("\n");
        sb.append("Pelanggan: ").append(d.penjualan.pelangganNama).append("\n");
        sb.append("--------------------------------\n");
        for (ModelBisnis.ItemStruk it : d.items) {
            sb.append(it.varianNama).append("\n");
            sb.append("  ").append(it.qty).append(" ").append(it.satuanNama)
              .append(" x ").append(Util.rupiah(it.hargaSatuan))
              .append(" = ").append(Util.rupiah(it.subtotal)).append("\n");
        }
        sb.append("--------------------------------\n");
        sb.append("Total    : ").append(Util.rupiah(d.penjualan.total)).append("\n");
        sb.append("Dibayar  : ").append(Util.rupiah(d.penjualan.dibayar)).append("\n");
        sb.append("Sisa     : ").append(Util.rupiah(d.penjualan.sisa())).append("\n");
        if (d.penjualan.retur) sb.append("STATUS   : DIRETUR\n");
        if (d.penjualan.voided) sb.append("STATUS   : DIBATALKAN\n");
        String text = sb.toString();

        new AlertDialog.Builder(this)
            .setTitle("Struk " + d.penjualan.nomor)
            .setMessage(text)
            .setPositiveButton("Bagikan", (dg, w) -> {
                Intent send = new Intent(Intent.ACTION_SEND);
                send.setType("text/plain");
                send.putExtra(Intent.EXTRA_TEXT, text);
                startActivity(Intent.createChooser(send, "Bagikan struk"));
            })
            .setNeutralButton("Cetak", (dg, w) -> cetakStruk(d, text))
            .setNegativeButton("Tutup", null)
            .show();
    }

    private void cetakStruk(ModelBisnis.PenjualanDetail d, String text) {
        try {
            Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
            p.setTypeface(Typeface.MONOSPACE);
            p.setTextSize(24);
            p.setColor(Color.BLACK);
            String[] lines = text.split("\n");
            int lineH = 30;
            int width = 640;
            int height = 40 + lines.length * lineH;
            Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(bmp);
            c.drawColor(Color.WHITE);
            for (int i = 0; i < lines.length; i++) {
                c.drawText(lines[i], 20, 30 + i * lineH, p);
            }
            PrintHelper helper = new PrintHelper(this);
            helper.setScaleMode(PrintHelper.SCALE_MODE_FIT);
            helper.printBitmap("Struk " + d.penjualan.nomor, bmp);
        } catch (Exception e) {
            toast("Gagal menyiapkan struk");
        }
    }

    private void renderOpname() {
        content.addView(body("Masukkan qty fisik. Selisih stok langsung menyesuaikan batch dan laba bulan ini."));
        List<ModelBisnis.StokBaris> stok = repo.stok();
        if (stok.isEmpty()) { content.addView(body("Belum ada stok.")); return; }
        for (ModelBisnis.StokBaris s : stok) {
            LinearLayout c = card();
            c.setClickable(true);
            c.setOnClickListener(v -> dialogOpname(s));
            c.addView(judulIkon(R.drawable.ic_biz_opname, R.color.accent, s.produkNama + (s.varianNama.isEmpty() ? "" : " · " + s.varianNama), 15));
            c.addView(body("Sistem: " + s.qty + " " + s.satuan + " · ketuk untuk opname"));
            content.addView(c);
        }
    }

    private void dialogOpname(ModelBisnis.StokBaris s) {
        ModelBisnis.Varian v = repo.varianById(s.varianId);
        if (v != null && v.wajibSerial) {
            toast("Opname produk berserial belum didukung; gunakan retur/void");
            return;
        }
        LinearLayout box = form();
        EditText aktual = input("Qty aktual", InputType.TYPE_CLASS_NUMBER);
        aktual.setText(String.valueOf(s.qty));
        EditText catatan = input("Catatan (opsional)", InputType.TYPE_CLASS_TEXT);
        box.addView(aktual); box.addView(catatan);
        new AlertDialog.Builder(this)
            .setTitle("Opname · " + s.produkNama)
            .setView(box)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long selisih = repo.sesuaikanStok(s.varianId, parse(aktual), catatan.getText().toString().trim());
                    toast(selisih == 0 ? "Tidak ada selisih" : "Opname disimpan. Selisih " + selisih);
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void konfirmasiVoid(boolean penjualan, long id, String label) {
        new AlertDialog.Builder(this)
            .setTitle("Batalkan " + label + "?")
            .setMessage("Stok dan kas akan dikembalikan. Tindakan ini tidak bisa diurungkan.")
            .setPositiveButton("Batalkan", (d, w) -> {
                try {
                    if (penjualan) repo.voidPenjualan(id);
                    else repo.voidPembelian(id);
                    toast("Transaksi dibatalkan");
                    render();
                } catch (Exception e) { toast(pesan(e)); }
            })
            .setNegativeButton("Tidak", null)
            .show();
    }

    // ===== Helper ikon (redesign tahap 2) =====

    /** Tile ikon vektor dengan wadah membulat bg_ikon_kategori, gaya tahap 1/2. */
    private LinearLayout ikonTile(int drawable, int warna, int ukuran, int ikon) {
        LinearLayout tile = new LinearLayout(this);
        tile.setGravity(android.view.Gravity.CENTER);
        tile.setBackgroundResource(R.drawable.bg_ikon_kategori);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ukuran), dp(ukuran));
        lp.setMargins(0, 0, dp(10), 0);
        tile.setLayoutParams(lp);
        ImageView iv = new ImageView(this);
        iv.setImageResource(drawable);
        iv.setImageTintList(ColorStateList.valueOf(getColor(warna)));
        tile.addView(iv, new LinearLayout.LayoutParams(dp(ikon), dp(ikon)));
        return tile;
    }

    /** Baris judul kartu dengan tile ikon di kiri. */
    private LinearLayout judulIkon(int drawable, int warna, String teks, int sp) {
        LinearLayout r = row();
        r.addView(ikonTile(drawable, warna, 40, 22));
        r.addView(title(teks, sp));
        r.setPadding(0, 0, 0, dp(4));
        return r;
    }

    /** Judul seksi dengan tile ikon kecil. */
    private View seksi(int drawable, int warna, String teks) {
        LinearLayout r = row();
        r.addView(ikonTile(drawable, warna, 32, 18));
        r.addView(title(teks, 18));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(10), 0, dp(2));
        r.setLayoutParams(lp);
        return r;
    }

    /** Baris ikon kecil + teks (mis. nomor telepon kontak). */
    private LinearLayout barisIkon(int drawable, String teks) {
        LinearLayout r = row();
        ImageView iv = new ImageView(this);
        iv.setImageResource(drawable);
        iv.setImageTintList(ColorStateList.valueOf(getColor(R.color.muted)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(14), dp(14));
        lp.setMargins(0, 0, dp(6), 0);
        r.addView(iv, lp);
        r.addView(body(teks));
        return r;
    }

    /** Baris peringatan amber: ikon segitiga + teks warna warning. */
    private LinearLayout barisPeringatan(String teks) {
        LinearLayout r = row();
        ImageView iv = new ImageView(this);
        iv.setImageResource(R.drawable.ic_biz_peringatan);
        iv.setImageTintList(ColorStateList.valueOf(getColor(R.color.warning)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(16), dp(16));
        lp.setMargins(0, 0, dp(6), 0);
        r.addView(iv, lp);
        TextView t = new TextView(this);
        t.setText(teks);
        t.setTextSize(12);
        t.setTextColor(getColor(R.color.warning));
        r.addView(t);
        return r;
    }

    /** Beri ikon vektor di kiri teks tombol besar (tint putih). */
    private void ikonTombol(Button b, int drawable) {
        b.setCompoundDrawablesWithIntrinsicBounds(drawable, 0, 0, 0);
        b.setCompoundDrawableTintList(ColorStateList.valueOf(Color.WHITE));
        b.setCompoundDrawablePadding(dp(8));
    }

    /** Tombol kecil dengan ikon vektor di kiri teks (tint primary). */
    private Button smallIkon(String text, int drawable, View.OnClickListener l) {
        Button b = small(text, l);
        b.setCompoundDrawablesWithIntrinsicBounds(drawable, 0, 0, 0);
        b.setCompoundDrawableTintList(ColorStateList.valueOf(getColor(R.color.primary)));
        b.setCompoundDrawablePadding(dp(5));
        return b;
    }

    // ===== Helper UI =====

    private LinearLayout form() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(16), dp(8), dp(16), dp(8));
        return l;
    }

    private LinearLayout card() {
        LinearLayout c = new LinearLayout(this);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackgroundResource(R.drawable.bg_kartu);
        c.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        c.setLayoutParams(lp);
        return c;
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(this);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(android.view.Gravity.CENTER_VERTICAL);
        return r;
    }

    private TextView title(String text, int sp) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(sp);
        t.setTextColor(getColor(R.color.on_surface));
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(0, dp(2), 0, dp(2));
        return t;
    }

    private TextView body(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(12);
        t.setTextColor(getColor(R.color.muted));
        t.setPadding(0, dp(3), 0, dp(3));
        return t;
    }

    private TextView label(String text) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(11);
        t.setTextColor(getColor(R.color.muted));
        t.setPadding(0, dp(8), 0, dp(2));
        return t;
    }

    private EditText input(String hint, int type) {
        EditText e = new EditText(this);
        e.setHint(hint);
        e.setInputType(type);
        e.setTextColor(getColor(R.color.on_surface));
        e.setHintTextColor(getColor(R.color.muted));
        e.setBackgroundResource(R.drawable.bg_kartu);
        e.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(6), 0, dp(6));
        e.setLayoutParams(lp);
        return e;
    }

    private CheckBox check(String text) {
        CheckBox c = new CheckBox(this);
        c.setText(text);
        c.setTextColor(getColor(R.color.on_surface));
        c.setTextSize(12);
        return c;
    }

    private Spinner spinner() {
        Spinner s = new Spinner(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(4), 0, dp(6));
        s.setLayoutParams(lp);
        return s;
    }

    private ArrayAdapter<String> adapter(List<String> labels) {
        return new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, labels);
    }

    private Button button(String text) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.primary)));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, dp(8), 0, dp(4));
        b.setLayoutParams(lp);
        return b;
    }

    private Button small(String text, View.OnClickListener l) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(11);
        b.setMinHeight(0);
        b.setMinimumHeight(0);
        b.setPadding(dp(8), 0, dp(8), 0);
        b.setBackgroundTintList(android.content.res.ColorStateList.valueOf(getColor(R.color.surface)));
        b.setTextColor(getColor(R.color.primary));
        b.setOnClickListener(l);
        return b;
    }

    private long parse(EditText e) {
        try { return Long.parseLong(e.getText().toString().trim()); }
        catch (Exception ex) { return 0; }
    }

    private void toast(String s) {
        Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
    }

    private String pesan(Exception e) {
        return e.getMessage() == null ? "Terjadi kesalahan" : e.getMessage();
    }

    private int dp(int v) {
        return (int) (v * getResources().getDisplayMetrics().density);
    }
}