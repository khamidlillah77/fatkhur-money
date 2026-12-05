package com.fatkhur.money;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

public class DompetStripAdapter extends RecyclerView.Adapter<DompetStripAdapter.Holder> {

    private final List<Dompet> data = new ArrayList<>();
    private final DbHelper db;

    public DompetStripAdapter(DbHelper db) {
        this.db = db;
    }

    public void submit(List<Dompet> l) {
        data.clear();
        data.addAll(l);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_dompet_strip, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int pos) {
        Dompet d = data.get(pos);
        // Redesign 2027: ikon dompet vektor dipilih dari nama dompet
        h.ikon.setVisibility(View.GONE);
        h.ikonVektor.setVisibility(View.VISIBLE);
        h.ikonVektor.setImageResource(IkonKategori.drawableDompet(d.nama));
        h.nama.setText(d.nama);
        h.saldo.setText(Util.rupiah(db.saldoDompet(d)));
    }

    @Override
    public int getItemCount() {
        return data.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        TextView ikon, nama, saldo;
        ImageView ikonVektor;

        Holder(View v) {
            super(v);
            ikon = v.findViewById(R.id.tv_d_ikon);
            ikonVektor = v.findViewById(R.id.iv_d_ikon);
            nama = v.findViewById(R.id.tv_d_nama);
            saldo = v.findViewById(R.id.tv_d_saldo);
        }
    }
}
