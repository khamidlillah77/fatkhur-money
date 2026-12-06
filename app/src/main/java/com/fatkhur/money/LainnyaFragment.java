package com.fatkhur.money;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.widget.WidgetUpdater;

import java.util.Calendar;
import java.util.List;

public class LainnyaFragment extends Fragment {

    private DbHelper db;
    private HutangAdapter adapter;

    @Override
    public View onCreateView(@NonNull LayoutInflater inf, ViewGroup vg, Bundle s) {
        return inf.inflate(R.layout.page_lainnya, vg, false);
    }

    @Override
    public void onViewCreated(View v, Bundle s) {
        db = DbHelper.get(requireContext());

        adapter = new HutangAdapter();
        RecyclerView rv = v.findViewById(R.id.rv_hutang);
        rv.setLayoutManager(new LinearLayoutManager(requireContext()));
        rv.setAdapter(adapter);

        v.findViewById(R.id.btn_tambah_hutang).setOnClickListener(x -> dialogHutang(0));
        v.findViewById(R.id.btn_tambah_piutang).setOnClickListener(x -> dialogHutang(1));
        v.findViewById(R.id.btn_pin).setOnClickListener(x -> PinHelper.dialogPin(requireContext()));
        v.findViewById(R.id.btn_ai_langsung).setOnClickListener(x -> dialogAiLangsung());
        v.findViewById(R.id.btn_backup).setOnClickListener(x -> ExportHelper.backup(requireContext()));
        v.findViewById(R.id.btn_restore).setOnClickListener(x -> ExportHelper.restore(requireContext()));
        v.findViewById(R.id.btn_export_csv2).setOnClickListener(x -> ExportHelper.exportCsv(requireContext()));
        v.findViewById(R.id.btn_transfer).setOnClickListener(x -> dialogTransfer());
        v.findViewById(R.id.btn_kelola_dompet).setOnClickListener(x -> dialogKelolaDompet());
        v.findViewById(R.id.btn_kelola_kategori).setOnClickListener(x -> dialogKelolaKategori());
        v.findViewById(R.id.btn_tanya_ai).setOnClickListener(x ->
            startActivity(new android.content.Intent(requireContext(), TanyaAiActivity.class)));

        TextView tv = v.findViewById(R.id.tv_versi);
        tv.setText("Harta Manager v" + BuildConfig.VERSION_NAME);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (db == null || !isAdded()) return;
        try {
            adapter.submit(db.semuaHutang());
        } catch (Exception ignored) {
            // DB bermasalah: jangan crash
        }
    }

    /**
     * Pengaturan AI Langsung (BYOK): kunci Gemini & Groq milik pengguna.
     * Kunci disimpan MesinAiLangsung di SharedPreferences privat — tidak
     * masuk database dan tidak ikut backup/export.
     */
    private void dialogAiLangsung() {
        if (!isAdded()) return;
        android.content.Context ctx = requireContext();
        View v = LayoutInflater.from(ctx).inflate(R.layout.dialog_ai_langsung, null, false);
        EditText etGemini = v.findViewById(R.id.et_kunci_gemini);
        EditText etGroq = v.findViewById(R.id.et_kunci_groq);
        TextView stGemini = v.findViewById(R.id.tv_status_gemini);
        TextView stGroq = v.findViewById(R.id.tv_status_groq);

        String kg = com.fatkhur.money.ai.MesinAiLangsung.kunciGemini(ctx);
        String kq = com.fatkhur.money.ai.MesinAiLangsung.kunciGroq(ctx);
        etGemini.setText(kg);
        etGroq.setText(kq);
        stGemini.setText(kg.isEmpty() ? "Belum terisi" : "Sudah terisi ✓");
        stGroq.setText(kq.isEmpty() ? "Belum terisi" : "Sudah terisi ✓");

        new AlertDialog.Builder(ctx)
            .setView(v)
            .setPositiveButton("Simpan", (d, w) -> {
                com.fatkhur.money.ai.MesinAiLangsung.simpanKunci(ctx,
                    etGemini.getText().toString(), etGroq.getText().toString());
                Toast.makeText(ctx, "Kunci AI langsung disimpan", Toast.LENGTH_SHORT).show();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    /** Transfer uang antar dompet: catat keluar dari dompet A + masuk ke dompet B. */
    private void dialogTransfer() {
        if (!isAdded()) return;
        List<Dompet> dompet = db.semuaDompet();
        if (dompet.size() < 2) {
            Toast.makeText(requireContext(), "Butuh minimal 2 dompet", Toast.LENGTH_SHORT).show();
            return;
        }
        String[] nama = new String[dompet.size()];
        for (int i = 0; i < dompet.size(); i++) nama[i] = dompet.get(i).nama;

        new AlertDialog.Builder(requireContext())
            .setTitle("1/3 — Dari dompet mana?")
            .setItems(nama, (d1, w1) -> new AlertDialog.Builder(requireContext())
                .setTitle("2/3 — Ke dompet mana?")
                .setItems(nama, (d2, w2) -> {
                    if (w1 == w2) { Toast.makeText(requireContext(), "Dompet asal & tujuan sama", Toast.LENGTH_SHORT).show(); return; }
                    EditText et = new EditText(requireContext());
                    et.setHint("Nominal transfer");
                    et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                    new AlertDialog.Builder(requireContext())
                        .setTitle("3/3 — Berapa nominal?")
                        .setView(et)
                        .setPositiveButton("Transfer", (d3, w3) -> {
                            try {
                                long n = Long.parseLong(et.getText().toString().trim());
                                if (n <= 0) return;
                                Dompet asal = dompet.get(w1);
                                Dompet tujuan = dompet.get(w2);
                                if (db.saldoDompetById(asal.id) < n) {
                                    Toast.makeText(requireContext(), "Saldo " + asal.nama + " tidak cukup", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                if (!db.transferDana(asal.id, tujuan.id, n, "Transfer ke " + tujuan.nama)) {
                                    Toast.makeText(requireContext(), "Gagal transfer", Toast.LENGTH_SHORT).show();
                                    return;
                                }
                                WidgetUpdater.updateAll(requireContext());
                                Toast.makeText(requireContext(), "Transfer " + Util.rupiah(n), Toast.LENGTH_SHORT).show();
                            } catch (NumberFormatException e) {
                                Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                            }
                        })
                        .setNegativeButton("Batal", null)
                        .show();
                })
                .setNegativeButton("Batal", null)
                .show())
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogKelolaDompet() {
        if (!isAdded()) return;
        List<Dompet> dompet = db.semuaDompet();
        String[] nama = new String[dompet.size()];
        for (int i = 0; i < dompet.size(); i++) nama[i] = dompet.get(i).nama + " — " + Util.rupiah(db.saldoDompet(dompet.get(i)));

        new AlertDialog.Builder(requireContext())
            .setTitle("Kelola Dompet")
            .setItems(nama, (d, w) -> dialogEditDompet(dompet.get(w)))
            .setPositiveButton("+ Dompet Baru", (d, w) -> dialogEditDompet(null))
            .setNeutralButton("Tutup", null)
            .show();
    }

    private void dialogEditDompet(Dompet d) {
        if (!isAdded()) return;
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_dompet, null, false);
        EditText nama = v.findViewById(R.id.et_d_nama);
        EditText saldo = v.findViewById(R.id.et_d_saldo);

        if (d != null) {
            ((TextView) v.findViewById(R.id.tv_d_judul)).setText("Edit Dompet");
            nama.setText(d.nama);
            saldo.setText(String.valueOf(d.saldoAwal));
        }

        new AlertDialog.Builder(requireContext())
            .setView(v)
            .setPositiveButton("Simpan", (dg, w) -> {
                try {
                    String n = nama.getText().toString().trim();
                    long s = Long.parseLong(saldo.getText().toString().trim());
                    if (n.isEmpty()) { Toast.makeText(requireContext(), "Nama kosong", Toast.LENGTH_SHORT).show(); return; }
                    if (d == null) db.tambahDompet(n, s);
                    else db.ubahDompet(d.id, n, s);
                    adapter.submit(db.semuaHutang());
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Saldo tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .setNeutralButton(d == null ? null : "Hapus", (dg, w) -> {
                db.hapusDompet(d.id);
                adapter.submit(db.semuaHutang());
            })
            .show();
    }

    private void dialogKelolaKategori() {
        if (!isAdded()) return;
        String[] jenisLabel = {"Pengeluaran", "Pemasukan"};
        new AlertDialog.Builder(requireContext())
            .setTitle("Kelola Kategori")
            .setItems(jenisLabel, (d, w) -> daftarKategori(w))
            .setNeutralButton("Tutup", null)
            .show();
    }

    private void daftarKategori(int jenis) {
        if (!isAdded()) return;
        List<Kategori> kat = db.kategoriByJenis(jenis);
        String[] nama = new String[kat.size()];
        for (int i = 0; i < kat.size(); i++) nama[i] = kat.get(i).nama;

        new AlertDialog.Builder(requireContext())
            .setTitle("Kategori " + (jenis == 0 ? "Pengeluaran" : "Pemasukan"))
            .setItems(nama, (d, w) -> dialogEditKategori(kat.get(w)))
            .setPositiveButton("+ Kategori Baru", (d, w) -> dialogEditKategori(null, jenis))
            .setNeutralButton("Tutup", null)
            .show();
    }

    private void dialogEditKategori(Kategori k, int jenisBaru) {
        if (k == null) {
            if (!isAdded()) return;
            List<Kategori> ikons = db.kategoriByJenis(DbHelper.JENIS_KELUAR);
            EditText et = new EditText(requireContext());
            et.setHint("Nama kategori");
            new AlertDialog.Builder(requireContext())
                .setTitle("Kategori Baru")
                .setView(et)
                .setPositiveButton("Simpan", (d, w) -> {
                    String n = et.getText().toString().trim();
                    if (!n.isEmpty()) {
                        db.tambahKategori(n, "🏷️", jenisBaru);
                        Toast.makeText(requireContext(), "Kategori ditambah", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Batal", null)
                .show();
            return;
        }
        dialogEditKategori(k);
    }

    private void dialogEditKategori(Kategori k) {
        if (!isAdded()) return;
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_dompet, null, false);
        EditText nama = v.findViewById(R.id.et_d_nama);
        EditText saldo = v.findViewById(R.id.et_d_saldo);
        ((TextView) v.findViewById(R.id.tv_d_judul)).setText("Edit Kategori: " + k.nama);
        nama.setText(k.nama);
        saldo.setVisibility(View.GONE);

        new AlertDialog.Builder(requireContext())
            .setView(v)
            .setPositiveButton("Simpan", (dg, w) -> {
                String n = nama.getText().toString().trim();
                if (!n.isEmpty()) {
                    db.ubahKategori(k.id, n, k.ikon);
                    Toast.makeText(requireContext(), "Diubah", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .setNeutralButton("Hapus", (dg, w) -> {
                db.hapusKategori(k.id);
                Toast.makeText(requireContext(), "Kategori dihapus", Toast.LENGTH_SHORT).show();
            })
            .show();
    }

    private void dialogHutang(int jenis) {
        if (!isAdded()) return;
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_hutang, null, false);
        EditText nama = v.findViewById(R.id.et_h_nama);
        EditText nominal = v.findViewById(R.id.et_h_nominal);
        EditText ket = v.findViewById(R.id.et_h_ket);
        EditText tempo = v.findViewById(R.id.et_h_tempo);
        ((TextView) v.findViewById(R.id.tv_h_judul)).setText(jenis == 0 ? "Hutang Baru (saya berutang)" : "Piutang Baru (saya dipinjami)");
        Spinner spDompet = v.findViewById(R.id.sp_h_dompet);
        isiSpinnerDompet(spDompet, 0);

        new AlertDialog.Builder(requireContext())
            .setView(v)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long n = Long.parseLong(nominal.getText().toString().trim());
                    long jatuh = 0;
                    try {
                        int hari = Integer.parseInt(tempo.getText().toString().trim());
                        if (hari > 0) {
                            Calendar c = Calendar.getInstance();
                            c.add(Calendar.DAY_OF_MONTH, hari);
                            jatuh = c.getTimeInMillis();
                        }
                    } catch (Exception ignored) { }
                    db.tambahHutang(jenis, nama.getText().toString().trim(), n,
                        ket.getText().toString().trim(), jatuh, dompetTerpilih(spDompet));
                    adapter.submit(db.semuaHutang());
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private class HutangAdapter extends RecyclerView.Adapter<HutangHolder> {
        private final List<Hutang> data = new java.util.ArrayList<>();
        private android.content.Context ctx;

        void submit(List<Hutang> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public HutangHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            ctx = p.getContext();
            return new HutangHolder(LayoutInflater.from(ctx).inflate(R.layout.item_hutang, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull HutangHolder h, int pos) {
            Hutang t = data.get(pos);
            boolean piutang = t.jenis == 1;
            long sisa = t.nominal - t.terbayar;

            h.ikon.setImageResource(piutang ? R.drawable.ic_aksi_masuk : R.drawable.ic_aksi_keluar);
            h.ikon.setColorFilter(ctx.getColor(piutang ? R.color.income : R.color.expense));
            h.nama.setText(t.nama + (piutang ? " (dipinjami)" : " (hutang)"));
            String sub = Util.rupiah(sisa) + " tersisa dari " + Util.rupiah(t.nominal)
                + " · " + namaDompet(t.dompetId);
            if (t.jatuhTempo > 0) sub += " · tempo " + Util.tanggal(t.jatuhTempo);
            h.sub.setText(sub);
            h.bayar.setOnClickListener(x -> {
                if (sisa <= 0 || !isAdded()) return;
                long dompetId = t.dompetId > 0 ? t.dompetId : dompetPertama();
                if (dompetId <= 0) {
                    Toast.makeText(requireContext(), "Belum ada dompet", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!piutang && db.saldoDompetById(dompetId) < sisa) {
                    Toast.makeText(requireContext(), "Saldo " + db.dompetById(dompetId).nama + " tidak cukup", Toast.LENGTH_SHORT).show();
                    return;
                }
                long dibayar = db.lunaskanHutang(t.id, piutang ? kategoriLainnyaMasuk() : kategoriLainnyaKeluar());
                if (dibayar <= 0) {
                    Toast.makeText(requireContext(), "Gagal melunasi", Toast.LENGTH_SHORT).show();
                    return;
                }
                WidgetUpdater.updateAll(ctx);
                Toast.makeText(ctx, "Lunas: " + Util.rupiah(dibayar), Toast.LENGTH_SHORT).show();
                adapter.submit(db.semuaHutang());
            });
            h.itemView.setOnLongClickListener(x -> {
                if (!isAdded()) return true;
                new AlertDialog.Builder(requireContext())
                    .setTitle("Hapus")
                    .setMessage(t.nama)
                    .setPositiveButton("Hapus", (d, w) -> { db.hapusHutang(t.id); adapter.submit(db.semuaHutang()); })
                    .setNegativeButton("Batal", null)
                    .show();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }

    static class HutangHolder extends RecyclerView.ViewHolder {
        TextView nama, sub;
        android.widget.ImageView ikon;
        View bayar;

        HutangHolder(View v) {
            super(v);
            ikon = v.findViewById(R.id.iv_h_ikon);
            nama = v.findViewById(R.id.tv_h_nama);
            sub = v.findViewById(R.id.tv_h_sub);
            bayar = v.findViewById(R.id.btn_bayar);
        }
    }

    private long kategoriLainnyaKeluar() {
        List<Kategori> l = db.kategoriByJenis(DbHelper.JENIS_KELUAR);
        return l.isEmpty() ? 0 : l.get(l.size() - 1).id;
    }

    private long kategoriLainnyaMasuk() {
        List<Kategori> l = db.kategoriByJenis(DbHelper.JENIS_MASUK);
        return l.isEmpty() ? 0 : l.get(l.size() - 1).id;
    }

    private long dompetPertama() {
        List<Dompet> d = db.semuaDompet();
        return d.isEmpty() ? 0 : d.get(0).id;
    }

    private String namaDompet(long id) {
        long dipakai = id > 0 ? id : dompetPertama();
        if (dipakai <= 0) return "—";
        return db.dompetById(dipakai).nama;
    }

    private void isiSpinnerDompet(Spinner sp, long selectedId) {
        List<Dompet> l = db.semuaDompet();
        String[] nama = new String[l.size()];
        int idx = 0;
        for (int i = 0; i < l.size(); i++) {
            Dompet d = l.get(i);
            nama[i] = d.nama + " · " + Util.rupiah(db.saldoDompet(d));
            if (d.id == selectedId) idx = i;
        }
        sp.setAdapter(new ArrayAdapter<>(requireContext(),
            android.R.layout.simple_spinner_dropdown_item, nama));
        if (idx < nama.length) sp.setSelection(idx);
    }

    private long dompetTerpilih(Spinner sp) {
        int pos = sp.getSelectedItemPosition();
        List<Dompet> l = db.semuaDompet();
        return pos >= 0 && pos < l.size() ? l.get(pos).id : 0;
    }
}
