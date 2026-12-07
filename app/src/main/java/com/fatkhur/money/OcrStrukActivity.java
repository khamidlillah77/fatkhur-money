package com.fatkhur.money;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.ocr.ParserStruk;
import com.fatkhur.money.widget.WidgetUpdater;
import com.google.android.material.imageview.ShapeableImageView;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.latin.TextRecognizerOptions;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class OcrStrukActivity extends AppCompatActivity {

    private static final int MAKS_DIMENSI = 1600;

    private final List<ParserStruk.Item> items = new ArrayList<>();
    private ItemAdapter adapter;
    private TextRecognizer recognizer;
    private ActivityResultLauncher<Intent> kameraLauncher;
    private ActivityResultLauncher<Intent> galeriLauncher;
    private Uri uriKamera;

    private ImageView ivStruk;
    private ProgressBar progress;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_ocr);

        recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS);

        ivStruk = findViewById(R.id.iv_struk);
        progress = findViewById(R.id.progress);
        RecyclerView rv = findViewById(R.id.rv_item);
        adapter = new ItemAdapter();
        rv.setLayoutManager(new LinearLayoutManager(this));
        rv.setAdapter(adapter);

        kameraLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && uriKamera != null) {
                    prosesUri(uriKamera);
                }
            });

        galeriLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    prosesUri(result.getData().getData());
                }
            });

        findViewById(R.id.btn_kamera).setOnClickListener(v -> {
            try {
                File dir = new File(getCacheDir(), "kamera");
                dir.mkdirs();
                File f = File.createTempFile("struk_", ".jpg", dir);
                uriKamera = FileProvider.getUriForFile(this, "com.fatkhur.money.files", f);
                Intent i = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
                i.putExtra(MediaStore.EXTRA_OUTPUT, uriKamera);
                kameraLauncher.launch(i);
            } catch (Exception e) {
                Toast.makeText(this, "Kamera gagal dibuka", Toast.LENGTH_SHORT).show();
            }
        });

        findViewById(R.id.btn_galeri).setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_GET_CONTENT);
            i.setType("image/*");
            galeriLauncher.launch(Intent.createChooser(i, "Pilih foto struk"));
        });

        findViewById(R.id.btn_simpan).setOnClickListener(v -> simpan());
    }

    private void prosesUri(Uri uri) {
        progress.setVisibility(View.VISIBLE);
        try {
            Bitmap bmp = muatBitmap(uri);
            if (bmp == null) {
                progress.setVisibility(View.GONE);
                Toast.makeText(this, "Gambar gagal dimuat", Toast.LENGTH_SHORT).show();
                return;
            }
            ivStruk.setImageBitmap(bmp);
            parseDenganVision(bmp);
        } catch (Exception e) {
            progress.setVisibility(View.GONE);
            Toast.makeText(this, "Gambar gagal dimuat", Toast.LENGTH_SHORT).show();
        }
    }

    /**
     * Jalur UTAMA (v2.2.25): kirim GAMBAR ke endpoint vision server
     * (/v1/ocr) — model membaca foto struk/catatan langsung. Coba prompt
     * struk dulu, lalu prompt catatan tulisan tangan. Keduanya gagal
     * (server mati, kuota habis, hasil kosong) → jatuh ke pipa teks
     * ML Kit di {@link #parseDenganTeksMlKit(Bitmap)}.
     */
    private void parseDenganVision(Bitmap bmp) {
        progress.setVisibility(View.VISIBLE);
        TanyaAiActivity.strukturkanStrukVision(this, bmp, hasil -> {
            if (tampilkanHasil(hasil, true)) {
                progress.setVisibility(View.GONE);
                return;
            }
            // Bukan struk cetak? Coba mode catatan tulisan tangan
            // (daftar belanja tangan) — tetap lewat vision.
            TanyaAiActivity.strukturkanCatatanVision(this, bmp, hasilCatatan -> {
                if (tampilkanHasil(hasilCatatan, false)) {
                    progress.setVisibility(View.GONE);
                    Toast.makeText(OcrStrukActivity.this,
                        "Catatan terbaca — periksa item & isi totalnya sebelum simpan.",
                        Toast.LENGTH_LONG).show();
                    return;
                }
                // Vision tidak berhasil → cadangan: teks ML Kit.
                parseDenganTeksMlKit(bmp);
            });
        });
    }

    /**
     * Cadangan lapis kedua: baca teks foto dengan ML Kit di perangkat,
     * lalu susun itemnya lewat jalur teks Server AI / parser lokal.
     */
    private void parseDenganTeksMlKit(Bitmap bmp) {
        recognizer.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener(text -> {
                List<String> baris = new ArrayList<>();
                for (com.google.mlkit.vision.text.Text.TextBlock block : text.getTextBlocks()) {
                    for (com.google.mlkit.vision.text.Text.Line line : block.getLines()) {
                        baris.add(line.getText());
                    }
                }
                ivStruk.setTag(baris); // simpan baris mentah utk AI
                parseDenganAi(baris);
            })
            .addOnFailureListener(e -> {
                progress.setVisibility(View.GONE);
                Toast.makeText(this, "OCR gagal: " + e.getMessage(), Toast.LENGTH_LONG).show();
            });
    }

    /**
     * Isi daftar item dari hasil susunan AI (vision maupun teks).
     * Mode struk: harga wajib > 0. Mode catatan: harga boleh 0.
     * Mengembalikan true bila ada item yang tampil.
     */
    private boolean tampilkanHasil(List<TanyaAiActivity.ParserStrukHasil> hasil,
                                     boolean modeStruk) {
        if (hasil == null || hasil.isEmpty()) return false;
        items.clear();
        for (TanyaAiActivity.ParserStrukHasil h : hasil) {
            if (h.nama == null || h.nama.length() < 2) continue;
            if (modeStruk) {
                if (h.harga > 0) items.add(new ParserStruk.Item(h.nama, h.harga, ""));
            } else {
                items.add(new ParserStruk.Item(h.nama, Math.max(0, h.harga), ""));
            }
        }
        if (items.isEmpty()) return false;
        adapter.notifyDataSetChanged();
        isiTotalOtomatis();
        return true;
    }

    /**
     * Coba parse via Server AI (teks ML Kit disusun server menjadi item);
     * server tidak terjangkau/gagal → mode catatan → parser lokal.
     */
    private void parseDenganAi(List<String> baris) {
        progress.setVisibility(View.VISIBLE);
        TanyaAiActivity.strukturkanStruk(this, baris, hasil -> {
            progress.setVisibility(View.GONE);
            if (tampilkanHasil(hasil, true)) return;
            // Bukan struk cetak? Coba mode catatan tulisan tangan
            // (daftar belanja tangan) sebelum menyerah ke parser lokal.
            progress.setVisibility(View.VISIBLE);
            TanyaAiActivity.strukturkanCatatan(this, baris, hasilCatatan -> {
                progress.setVisibility(View.GONE);
                if (tampilkanHasil(hasilCatatan, false)) {
                    Toast.makeText(OcrStrukActivity.this,
                        "Catatan terbaca — periksa item & isi totalnya sebelum simpan.",
                        Toast.LENGTH_LONG).show();
                    return;
                }
                // fallback terakhir: parser lokal
                items.clear();
                items.addAll(ParserStruk.parse(baris));
                adapter.notifyDataSetChanged();
                isiTotalOtomatis();
                if (items.isEmpty()) {
                    Toast.makeText(OcrStrukActivity.this,
                        "Tidak ada item terdeteksi. Cek kualitas foto.", Toast.LENGTH_LONG).show();
                }
            });
        });
    }

    private void isiTotalOtomatis() {
        long total = 0;
        for (ParserStruk.Item it : items) total += it.harga;
        if (total > 0) {
            ((EditText) findViewById(R.id.et_total)).setText(String.valueOf(total));
        }
    }

    private Bitmap muatBitmap(Uri uri) throws Exception {
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inJustDecodeBounds = true;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(in, null, o);
        }
        int sample = 1;
        while (o.outWidth / sample > MAKS_DIMENSI || o.outHeight / sample > MAKS_DIMENSI) sample *= 2;
        BitmapFactory.Options o2 = new BitmapFactory.Options();
        o2.inSampleSize = sample;
        try (InputStream in = getContentResolver().openInputStream(uri)) {
            return BitmapFactory.decodeStream(in, null, o2);
        }
    }

    private void simpan() {
        if (items.isEmpty()) {
            Toast.makeText(this, "Tidak ada item untuk disimpan", Toast.LENGTH_SHORT).show();
            return;
        }
        CharSequence cs = ((EditText) findViewById(R.id.et_total)).getText();
        long total;
        try {
            total = Long.parseLong(cs.toString().trim());
        } catch (NumberFormatException e) {
            total = 0;
        }
        if (total <= 0) {
            for (ParserStruk.Item it : items) total += it.harga;
        }

        StringBuilder sb = new StringBuilder("Struk:\n");
        for (ParserStruk.Item it : items) {
            sb.append("• ").append(it.nama).append(" ").append(Util.rupiah(it.harga)).append("\n");
        }

        long kategoriId = pilihKategori();
        long dompetId = pilihDompet();
        DbHelper.get(this).tambahTransaksi(DbHelper.JENIS_KELUAR, total, kategoriId, dompetId, sb.toString().trim());
        WidgetUpdater.updateAll(this);
        Toast.makeText(this, "Tersimpan: " + Util.rupiah(total), Toast.LENGTH_LONG).show();
        finish();
    }

    private long pilihKategori() {
        List<Kategori> list = DbHelper.get(this).kategoriByJenis(DbHelper.JENIS_KELUAR);
        for (Kategori k : list) {
            if (k.nama.toLowerCase().contains("belanja") || k.nama.toLowerCase().contains("makan")) return k.id;
        }
        return list.isEmpty() ? 0 : list.get(0).id;
    }

    private long pilihDompet() {
        List<Dompet> list = DbHelper.get(this).semuaDompet();
        return list.isEmpty() ? 0 : list.get(0).id;
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        recognizer.close();
    }

    private class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.Holder> {

        @NonNull
        @Override
        public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_struk, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull Holder h, int pos) {
            ParserStruk.Item it = items.get(pos);
            h.nama.setText(it.nama);
            h.harga.setText(Util.rupiah(it.harga));
            h.barisAsli.setText(it.barisAsli);
            h.hapus.setOnClickListener(v -> {
                items.remove(h.getBindingAdapterPosition());
                notifyDataSetChanged();
            });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class Holder extends RecyclerView.ViewHolder {
            TextView nama, harga, barisAsli;
            ImageButton hapus;

            Holder(View v) {
                super(v);
                nama = v.findViewById(R.id.tv_nama);
                harga = v.findViewById(R.id.tv_harga);
                barisAsli = v.findViewById(R.id.tv_baris_asli);
                hapus = v.findViewById(R.id.btn_hapus);
            }
        }
    }
}
