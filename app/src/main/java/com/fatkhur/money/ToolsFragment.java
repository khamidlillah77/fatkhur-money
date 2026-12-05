package com.fatkhur.money;

import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.fatkhur.money.widget.WidgetUpdater;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

public class ToolsFragment extends Fragment {

    private DbHelper db;
    private BudgetAdapter budgetAdapter;
    private TagihanAdapter tagihanAdapter;
    private RutinAdapter rutinAdapter;
    private TargetAdapter targetAdapter;

    @Override
    public View onCreateView(@NonNull LayoutInflater inf, ViewGroup vg, Bundle s) {
        return inf.inflate(R.layout.page_tools, vg, false);
    }

    @Override
    public void onViewCreated(View v, Bundle s) {
        db = DbHelper.get(requireContext());

        budgetAdapter = new BudgetAdapter();
        RecyclerView rvB = v.findViewById(R.id.rv_budget);
        rvB.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvB.setAdapter(budgetAdapter);

        tagihanAdapter = new TagihanAdapter();
        RecyclerView rvT = v.findViewById(R.id.rv_tagihan);
        rvT.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvT.setAdapter(tagihanAdapter);

        targetAdapter = new TargetAdapter();
        RecyclerView rvG = v.findViewById(R.id.rv_target);
        rvG.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvG.setAdapter(targetAdapter);

        rutinAdapter = new RutinAdapter();
        RecyclerView rvR = v.findViewById(R.id.rv_rutin);
        rvR.setLayoutManager(new LinearLayoutManager(requireContext()));
        rvR.setAdapter(rutinAdapter);

        v.findViewById(R.id.btn_tambah_budget).setOnClickListener(x -> dialogBudget());
        v.findViewById(R.id.btn_tambah_tagihan).setOnClickListener(x -> dialogTagihan());
        v.findViewById(R.id.btn_tambah_rutin).setOnClickListener(x -> dialogRutin());
        v.findViewById(R.id.btn_tambah_target).setOnClickListener(x -> dialogTarget(-1));
    }

    @Override
    public void onResume() {
        super.onResume();
        refresh();
    }

    private void refresh() {
        if (db == null || !isAdded()) return;
        try {
            budgetAdapter.submit(db.semuaBudget(), db.pengeluaranPerKategoriBulanIni());
            tagihanAdapter.submit(db.semuaTagihan());
            rutinAdapter.submit(db.semuaRutin());
            targetAdapter.submit(db.semuaTarget());
        } catch (Exception ignored) {
            // DB bermasalah: tampil kosong, jangan crash
        }
    }

    private void dialogBudget() {
        if (!isAdded()) return;
        List<Kategori> kat = db.kategoriByJenis(DbHelper.JENIS_KELUAR);
        String[] nama = new String[kat.size()];
        for (int i = 0; i < kat.size(); i++) nama[i] = kat.get(i).nama;

        new AlertDialog.Builder(requireContext())
            .setTitle("Atur budget kategori")
            .setItems(nama, (d, w) -> inputNominalBudget(kat.get(w)))
            .show();
    }

    private void inputNominalBudget(Kategori k) {
        if (!isAdded()) return;
        EditText et = new EditText(requireContext());
        et.setHint("Batas per bulan, contoh 1000000");
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        for (Budget b : db.semuaBudget()) {
            if (b.kategoriId == k.id) et.setText(String.valueOf(b.batas));
        }

        new AlertDialog.Builder(requireContext())
            .setTitle("Budget: " + k.nama)
            .setView(et)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    db.simpanBudget(k.id, Long.parseLong(et.getText().toString().trim()));
                    refresh();
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNeutralButton("Hapus budget", (d, w) -> {
                db.simpanBudget(k.id, 0);
                refresh();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogTagihan() {
        if (!isAdded()) return;
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_hutang, null, false);
        EditText nama = v.findViewById(R.id.et_h_nama);
        EditText nominal = v.findViewById(R.id.et_h_nominal);
        EditText ket = v.findViewById(R.id.et_h_ket);
        EditText tempo = v.findViewById(R.id.et_h_tempo);
        ((TextView) v.findViewById(R.id.tv_h_judul)).setText("Tagihan Rutin Baru");
        ket.setHint("Tanggal tagihan tiap bulan (1..28)");
        tempo.setVisibility(View.GONE);
        Spinner spDompet = v.findViewById(R.id.sp_h_dompet);
        isiSpinnerDompet(spDompet, 0);

        new AlertDialog.Builder(requireContext())
            .setView(v)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long n = Long.parseLong(nominal.getText().toString().trim());
                    int hari = 1;
                    try { hari = Integer.parseInt(ket.getText().toString().trim()); } catch (Exception ignored) { }
                    hari = Math.max(1, Math.min(28, hari));
                    db.tambahTagihan(nama.getText().toString().trim(), n, hari, dompetTerpilih(spDompet));
                    refresh();
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    // ===== Adapter Budget =====

    private class BudgetAdapter extends RecyclerView.Adapter<BudgetHolder> {
        private final List<Budget> data = new ArrayList<>();
        private HashMap<Long, Long> pakai = new HashMap<>();
        private android.content.Context ctx;

        void submit(List<Budget> l, HashMap<Long, Long> p) {
            data.clear();
            data.addAll(l);
            pakai = p;
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public BudgetHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            ctx = p.getContext();
            return new BudgetHolder(LayoutInflater.from(ctx).inflate(R.layout.item_budget, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull BudgetHolder h, int pos) {
            Budget b = data.get(pos);
            Kategori k = db.kategoriById(b.kategoriId);
            long terpakai = pakai.getOrDefault(b.kategoriId, 0L);
            int persen = (int) Math.min(100, terpakai * 100 / b.batas);

            IkonKategori.tampilkan(h.gambar, h.ikon, k.ikon);
            h.nama.setText(k.nama);
            h.nilai.setText(Util.rupiah(terpakai) + " / " + Util.rupiah(b.batas));
            h.bar.setProgress(persen);

            boolean lewat = terpakai >= b.batas;
            boolean hampir = persen >= 80;
            h.status.setText(lewat ? "Melebihi budget!"
                : hampir ? "Hampir habis (" + persen + "%)"
                : "Sisa " + Util.rupiah(Math.max(0, b.batas - terpakai)));
            if (lewat || hampir) {
                android.graphics.drawable.Drawable peringatan =
                    androidx.core.content.ContextCompat.getDrawable(ctx, R.drawable.ic_biz_peringatan);
                int s = (int) (12 * ctx.getResources().getDisplayMetrics().density);
                if (peringatan != null) peringatan.setBounds(0, 0, s, s);
                h.status.setCompoundDrawables(peringatan, null, null, null);
                h.status.setCompoundDrawableTintList(android.content.res.ColorStateList.valueOf(
                    ctx.getColor(lewat ? R.color.expense : R.color.warning)));
                h.status.setCompoundDrawablePadding((int) (4 * ctx.getResources().getDisplayMetrics().density));
            } else {
                h.status.setCompoundDrawables(null, null, null, null);
            }
            h.status.setTextColor(ctx.getColor(lewat || hampir ? R.color.expense : R.color.muted));
            h.bar.setProgressTintList(android.content.res.ColorStateList.valueOf(
                ctx.getColor(lewat ? R.color.expense : hampir ? Color.rgb(253, 203, 110) : R.color.income)));

            h.itemView.setOnClickListener(x -> {
                if (!isAdded()) return;
                inputNominalBudget(k);
            });
            h.itemView.setOnLongClickListener(x -> {
                if (!isAdded()) return true;
                db.simpanBudget(k.id, 0);
                refresh();
                return true;
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }

    static class BudgetHolder extends RecyclerView.ViewHolder {
        TextView ikon, nama, nilai, status;
        android.widget.ImageView gambar;
        ProgressBar bar;

        BudgetHolder(View v) {
            super(v);
            ikon = v.findViewById(R.id.tv_b_ikon);
            gambar = v.findViewById(R.id.iv_b_ikon);
            nama = v.findViewById(R.id.tv_b_nama);
            nilai = v.findViewById(R.id.tv_b_nilai);
            status = v.findViewById(R.id.tv_b_status);
            bar = v.findViewById(R.id.pb_budget);
        }
    }

    // ===== Adapter Tagihan =====

    private class TagihanAdapter extends RecyclerView.Adapter<TagihanHolder> {
        private final List<Tagihan> data = new ArrayList<>();
        private android.content.Context ctx;

        void submit(List<Tagihan> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public TagihanHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            ctx = p.getContext();
            return new TagihanHolder(LayoutInflater.from(ctx).inflate(R.layout.item_tagihan, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull TagihanHolder h, int pos) {
            Tagihan t = data.get(pos);
            h.nama.setText(t.nama);
            String kapan = t.terakhirDicatat == 0 ? "belum pernah dicatat"
                : "terakhir: " + Util.tanggal(t.terakhirDicatat);
            h.sub.setText("Tgl " + t.hariKe + " tiap bulan · " + namaDompet(t.dompetId) + " · " + kapan);
            h.nominal.setText(Util.rupiah(t.nominal));
            h.catat.setOnClickListener(x -> {
                if (!isAdded()) return;
                long dompetId = t.dompetId > 0 ? t.dompetId : dompetPertama();
                if (dompetId <= 0) {
                    Toast.makeText(requireContext(), "Belum ada dompet", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (db.saldoDompetById(dompetId) < t.nominal) {
                    Toast.makeText(requireContext(), "Saldo " + db.dompetById(dompetId).nama + " tidak cukup", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (!db.catatTagihan(t.id, db.kategoriTagihanId())) {
                    Toast.makeText(requireContext(), "Gagal mencatat tagihan", Toast.LENGTH_SHORT).show();
                    return;
                }
                WidgetUpdater.updateAll(requireContext());
                Toast.makeText(requireContext(), "Tercatat: " + Util.rupiah(t.nominal), Toast.LENGTH_SHORT).show();
                refresh();
            });
            h.itemView.setOnLongClickListener(x -> {
                if (!isAdded()) return true;
                new AlertDialog.Builder(requireContext())
                    .setTitle("Hapus tagihan")
                    .setMessage(t.nama)
                    .setPositiveButton("Hapus", (d, w) -> { db.hapusTagihan(t.id); refresh(); })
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

    static class TagihanHolder extends RecyclerView.ViewHolder {
        TextView nama, sub, nominal;
        View catat;

        TagihanHolder(View v) {
            super(v);
            nama = v.findViewById(R.id.tv_t_nama);
            sub = v.findViewById(R.id.tv_t_sub);
            nominal = v.findViewById(R.id.tv_t_nominal);
            catat = v.findViewById(R.id.btn_catat);
        }
    }

    // ===== Dialog Target =====

    private void dialogTarget(int posisi) {
        if (!isAdded()) return;
        EditText etNama = new EditText(requireContext());
        etNama.setHint("Nama target, contoh: Dana Haji");

        if (posisi >= 0) {
            Target t = targetAdapter.data.get(posisi);
            etNama.setText(t.nama);
        }

        new AlertDialog.Builder(requireContext())
            .setTitle(posisi >= 0 ? "Ubah nama target" : "Target Tabungan Baru")
            .setView(etNama)
            .setPositiveButton("Lanjut", (d, w) -> {
                String nama = etNama.getText().toString().trim();
                if (nama.isEmpty()) {
                    Toast.makeText(requireContext(), "Nama kosong", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (posisi >= 0) { dialogSetorKe(targetAdapter.data.get(posisi)); return; }
                dialogNominalTarget(nama);
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogNominalTarget(String nama) {
        if (!isAdded()) return;
        EditText et = new EditText(requireContext());
        et.setHint("Nominal target, contoh 10000000");
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        new AlertDialog.Builder(requireContext())
            .setTitle(nama)
            .setView(et)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    long n = Long.parseLong(et.getText().toString().trim());
                    if (n <= 0) throw new NumberFormatException();
                    db.tambahTarget(nama, "🎯", n);
                    refresh();
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogSetorKe(Target t) {
        if (!isAdded()) return;
        long sisa = t.nominalTarget - t.terkumpul;
        if (sisa <= 0) {
            Toast.makeText(requireContext(), "Target sudah tercapai", Toast.LENGTH_SHORT).show();
            return;
        }

        List<Dompet> sumber = new ArrayList<>();
        for (Dompet d : db.semuaDompet()) {
            if (d.id != t.dompetId) sumber.add(d);
        }
        if (sumber.isEmpty()) {
            Toast.makeText(requireContext(), "Butuh dompet sumber selain dompet tabungan", Toast.LENGTH_SHORT).show();
            return;
        }

        LinearLayout kotak = new LinearLayout(requireContext());
        kotak.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        kotak.setPadding(pad, pad, pad, pad);

        TextView label = new TextView(requireContext());
        label.setText("Dari dompet");
        label.setTextColor(requireContext().getColor(R.color.muted));
        label.setTextSize(12);

        Spinner sp = new Spinner(requireContext());
        String[] nama = new String[sumber.size()];
        for (int i = 0; i < sumber.size(); i++) {
            Dompet d = sumber.get(i);
            nama[i] = d.nama + " · " + Util.rupiah(db.saldoDompet(d));
        }
        sp.setAdapter(new ArrayAdapter<>(requireContext(),
            android.R.layout.simple_spinner_dropdown_item, nama));

        EditText et = new EditText(requireContext());
        et.setHint("Jumlah setor (sisa " + Util.rupiah(sisa) + ")");
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);

        kotak.addView(label);
        kotak.addView(sp);
        kotak.addView(et);

        new AlertDialog.Builder(requireContext())
            .setTitle(t.nama + " · " + Util.rupiah(t.terkumpul) + " / " + Util.rupiah(t.nominalTarget))
            .setView(kotak)
            .setPositiveButton("Setor", (d, w) -> {
                int pos = sp.getSelectedItemPosition();
                if (pos < 0 || pos >= sumber.size()) return;
                Dompet asal = sumber.get(pos);
                long n;
                try {
                    n = Long.parseLong(et.getText().toString().trim());
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (n <= 0) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (db.saldoDompet(asal) < Math.min(n, sisa)) {
                    Toast.makeText(requireContext(), "Saldo " + asal.nama + " tidak cukup", Toast.LENGTH_SHORT).show();
                    return;
                }
                long disetor = db.setorTarget(t.id, n, asal.id);
                if (disetor <= 0) {
                    Toast.makeText(requireContext(), "Gagal menyetor", Toast.LENGTH_SHORT).show();
                    return;
                }
                WidgetUpdater.updateAll(requireContext());
                Toast.makeText(requireContext(), "Disetor " + Util.rupiah(disetor) + " ke tabungan", Toast.LENGTH_SHORT).show();
                if (t.terkumpul + disetor >= t.nominalTarget) {
                    Toast.makeText(requireContext(), "Target \"" + t.nama + "\" tercapai!", Toast.LENGTH_LONG).show();
                }
                refresh();
            })
            .setNeutralButton("Hapus target", (d, w) -> {
                db.hapusTarget(t.id);
                refresh();
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    // ===== Adapter Target =====

    private class TargetAdapter extends RecyclerView.Adapter<ToolsFragment.TargetHolder> {
        final List<Target> data = new ArrayList<>();
        private android.content.Context ctx;

        void submit(List<Target> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public ToolsFragment.TargetHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            ctx = p.getContext();
            return new TargetHolder(LayoutInflater.from(ctx).inflate(R.layout.item_target, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ToolsFragment.TargetHolder h, int pos) {
            Target t = data.get(pos);
            IkonKategori.tampilkan(h.gambar, h.ikon, t.ikon);
            h.nama.setText(t.nama);
            h.lunas.setVisibility(t.selesai ? View.VISIBLE : View.GONE);
            h.nilai.setText(Util.rupiah(t.terkumpul) + " / " + Util.rupiah(t.nominalTarget));
            h.persen.setText(t.persen() + "%");
            h.bar.setProgress(t.persen());
            h.bar.setProgressTintList(android.content.res.ColorStateList.valueOf(
                ctx.getColor(t.selesai ? R.color.income : R.color.primary)));

            h.itemView.setOnClickListener(x -> {
                if (!isAdded()) return;
                dialogSetorKe(t);
            });
            h.btnSetor.setOnClickListener(x -> {
                if (!isAdded()) return;
                dialogSetorKe(t);
            });
            h.btnHapus.setOnClickListener(x -> {
                if (!isAdded()) return;
                new AlertDialog.Builder(requireContext())
                    .setTitle("Hapus target")
                    .setMessage(t.nama)
                    .setPositiveButton("Hapus", (d, w) -> { db.hapusTarget(t.id); refresh(); })
                    .setNegativeButton("Batal", null)
                    .show();
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }

    static class TargetHolder extends RecyclerView.ViewHolder {
        TextView ikon, nama, nilai, persen, btnSetor, btnHapus;
        android.widget.ImageView gambar, lunas;
        ProgressBar bar;

        TargetHolder(View v) {
            super(v);
            ikon = v.findViewById(R.id.tv_tg_ikon);
            gambar = v.findViewById(R.id.iv_tg_ikon);
            lunas = v.findViewById(R.id.iv_tg_lunas);
            nama = v.findViewById(R.id.tv_tg_nama);
            nilai = v.findViewById(R.id.tv_tg_nilai);
            persen = v.findViewById(R.id.tv_tg_persen);
            bar = v.findViewById(R.id.pb_target);
            btnSetor = v.findViewById(R.id.btn_tg_setor);
            btnHapus = v.findViewById(R.id.btn_tg_hapus);
        }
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

    // ===== Tagihan Rutin (cicilan dengan target & periode) =====

    private void dialogRutin() {
        if (!isAdded()) return;
        View v = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_rutin, null, false);
        EditText nama = v.findViewById(R.id.et_r_nama);
        EditText target = v.findViewById(R.id.et_r_target);
        EditText per = v.findViewById(R.id.et_r_per);
        android.widget.Spinner sp = v.findViewById(R.id.sp_r_periode);
        sp.setAdapter(new android.widget.ArrayAdapter<>(requireContext(),
            android.R.layout.simple_spinner_dropdown_item, new String[]{"Harian", "Mingguan", "Bulanan"}));
        Spinner spDompet = v.findViewById(R.id.sp_r_dompet);
        isiSpinnerDompet(spDompet, 0);

        new AlertDialog.Builder(requireContext())
            .setView(v)
            .setPositiveButton("Simpan", (d, w) -> {
                try {
                    String n = nama.getText().toString().trim();
                    long t = Long.parseLong(target.getText().toString().trim());
                    long p = Long.parseLong(per.getText().toString().trim());
                    if (n.isEmpty() || t <= 0) throw new NumberFormatException();
                    db.tambahRutin(n, t, sp.getSelectedItemPosition(), p, dompetTerpilih(spDompet));
                    WidgetUpdater.updateAll(requireContext());
                    refresh();
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Isi nama & nominal dengan benar", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private void dialogBayarRutin(Rutin r) {
        if (!isAdded()) return;
        long sisa = r.target - r.terkumpul;
        if (sisa <= 0) {
            Toast.makeText(requireContext(), "Cicilan sudah lunas", Toast.LENGTH_SHORT).show();
            return;
        }
        long dompetId = r.dompetId > 0 ? r.dompetId : dompetPertama();
        if (dompetId <= 0) {
            Toast.makeText(requireContext(), "Belum ada dompet", Toast.LENGTH_SHORT).show();
            return;
        }

        EditText et = new EditText(requireContext());
        et.setHint("Jumlah bayar (sisa " + Util.rupiah(sisa) + ")");
        et.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        if (r.perPeriode > 0) et.setText(String.valueOf(r.perPeriode));

        new AlertDialog.Builder(requireContext())
            .setTitle("Bayar: " + r.nama + " · " + Util.rupiah(r.terkumpul) + " / " + Util.rupiah(r.target))
            .setMessage("Dari " + namaDompet(dompetId))
            .setView(et)
            .setPositiveButton("Bayar", (d, w) -> {
                try {
                    long n = Long.parseLong(et.getText().toString().trim());
                    if (n <= 0) throw new NumberFormatException();
                    long perlu = Math.min(n, sisa);
                    if (db.saldoDompetById(dompetId) < perlu) {
                        Toast.makeText(requireContext(), "Saldo " + db.dompetById(dompetId).nama + " tidak cukup", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    long dibayar = db.bayarRutin(r.id, n, db.kategoriCicilanId());
                    if (dibayar <= 0) {
                        Toast.makeText(requireContext(), "Gagal membayar", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    WidgetUpdater.updateAll(requireContext());
                    Toast.makeText(requireContext(), "Dibayar " + Util.rupiah(dibayar), Toast.LENGTH_SHORT).show();
                    refresh();
                } catch (NumberFormatException e) {
                    Toast.makeText(requireContext(), "Nominal tidak valid", Toast.LENGTH_SHORT).show();
                }
            })
            .setNegativeButton("Batal", null)
            .show();
    }

    private class RutinAdapter extends RecyclerView.Adapter<RutinHolder> {
        private final List<Rutin> data = new ArrayList<>();
        private android.content.Context ctx;

        void submit(List<Rutin> l) {
            data.clear();
            data.addAll(l);
            notifyDataSetChanged();
        }

        @NonNull
        @Override
        public RutinHolder onCreateViewHolder(@NonNull ViewGroup p, int vt) {
            ctx = p.getContext();
            return new RutinHolder(LayoutInflater.from(ctx).inflate(R.layout.item_rutin, p, false));
        }

        @Override
        public void onBindViewHolder(@NonNull RutinHolder h, int pos) {
            Rutin r = data.get(pos);
            h.nama.setText(r.nama);
            h.lunas.setVisibility(r.selesai ? View.VISIBLE : View.GONE);
            h.sub.setText("Cicilan " + Util.rupiah(r.perPeriode) + " / " + r.labelPeriode()
                + " · " + namaDompet(r.dompetId));
            h.nilai.setText(Util.rupiah(r.terkumpul) + " / " + Util.rupiah(r.target));
            h.persen.setText(r.persen() + "%");
            h.bar.setProgress(r.persen());
            h.bar.setProgressTintList(android.content.res.ColorStateList.valueOf(
                ctx.getColor(r.selesai ? R.color.income : R.color.primary)));

            h.itemView.setOnClickListener(x -> { if (isAdded()) dialogBayarRutin(r); });
            h.bayar.setOnClickListener(x -> { if (isAdded()) dialogBayarRutin(r); });
            h.hapus.setOnClickListener(x -> {
                if (!isAdded()) return;
                new AlertDialog.Builder(requireContext())
                    .setTitle("Hapus tagihan rutin")
                    .setMessage(r.nama)
                    .setPositiveButton("Hapus", (d, w) -> {
                        db.hapusRutin(r.id);
                        WidgetUpdater.updateAll(requireContext());
                        refresh();
                    })
                    .setNegativeButton("Batal", null)
                    .show();
            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }
    }

    static class RutinHolder extends RecyclerView.ViewHolder {
        TextView nama, sub, nilai, persen, bayar, hapus;
        android.widget.ImageView lunas;
        ProgressBar bar;

        RutinHolder(View v) {
            super(v);
            nama = v.findViewById(R.id.tv_rt_nama);
            lunas = v.findViewById(R.id.iv_rt_lunas);
            sub = v.findViewById(R.id.tv_rt_sub);
            nilai = v.findViewById(R.id.tv_rt_nilai);
            persen = v.findViewById(R.id.tv_rt_persen);
            bar = v.findViewById(R.id.pb_rutin);
            bayar = v.findViewById(R.id.btn_rt_bayar);
            hapus = v.findViewById(R.id.btn_rt_hapus);
        }
    }
}
