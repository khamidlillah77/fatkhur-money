package com.fatkhur.money.bisnis;

import java.util.ArrayList;
import java.util.List;

/** Model ringan modul bisnis; sengaja memakai field publik agar ringkas. */
public final class ModelBisnis {

    private ModelBisnis() { }

    public static class Produk {
        public long id;
        public String nama;
        public String kategori;
        public String satuanDasar;
        public boolean punyaVarian;
        public boolean wajibSerial;
        public boolean pakaiExpiry;
        public boolean aktif;

        public Produk(long id, String nama, String kategori, String satuanDasar,
                      int punyaVarian, int wajibSerial, int pakaiExpiry, int aktif) {
            this.id = id;
            this.nama = nama == null ? "" : nama;
            this.kategori = kategori == null ? "" : kategori;
            this.satuanDasar = satuanDasar == null ? "" : satuanDasar;
            this.punyaVarian = punyaVarian != 0;
            this.wajibSerial = wajibSerial != 0;
            this.pakaiExpiry = pakaiExpiry != 0;
            this.aktif = aktif != 0;
        }
    }

    public static class Varian {
        public long id;
        public long produkId;
        public String produkNama;
        public String sku;
        public String nama;
        public String barcode;
        public long stokMinimum;
        public long stok;
        public String satuanDasar;
        public boolean wajibSerial;

        public Varian(long id, long produkId, String produkNama, String sku, String nama,
                      String barcode, long stokMinimum, long stok, String satuanDasar,
                      int wajibSerial) {
            this.id = id;
            this.produkId = produkId;
            this.produkNama = produkNama == null ? "" : produkNama;
            this.sku = sku == null ? "" : sku;
            this.nama = nama == null ? "" : nama;
            this.barcode = barcode == null ? "" : barcode;
            this.stokMinimum = stokMinimum;
            this.stok = stok;
            this.satuanDasar = satuanDasar == null ? "" : satuanDasar;
            this.wajibSerial = wajibSerial != 0;
        }

        public String label() {
            return produkNama + (nama.isEmpty() ? "" : " · " + nama);
        }
    }

    public static class Satuan {
        public long id;
        public long produkId;
        public String nama;
        public long faktor;
        public boolean dasar;
        public long hargaJual;

        public Satuan(long id, long produkId, String nama, long faktor, int dasar, long hargaJual) {
            this.id = id;
            this.produkId = produkId;
            this.nama = nama == null ? "" : nama;
            this.faktor = Math.max(1, faktor);
            this.dasar = dasar != 0;
            this.hargaJual = hargaJual;
        }

        public String label() {
            return nama + (faktor > 1 ? " (" + faktor + ")" : "");
        }
    }

    public static class Serial {
        public long id;
        public long varianId;
        public long batchId;
        public String nomor;
        public int status; // 0 tersedia, 1 terjual, 2 retur/keluar
        public long tanggalMasuk;
        public long hpp;

        public Serial(long id, long varianId, long batchId, String nomor, int status,
                      long tanggalMasuk, long hpp) {
            this.id = id;
            this.varianId = varianId;
            this.batchId = batchId;
            this.nomor = nomor == null ? "" : nomor;
            this.status = status;
            this.tanggalMasuk = tanggalMasuk;
            this.hpp = hpp;
        }
    }

    public static class Batch {
        public long id;
        public long varianId;
        public String varianNama;
        public String kode;
        public long qtyAwal;
        public long qtySisa;
        public long hppPerDasar;
        public long hppTotal;
        public long hppTerpakai;
        public long tanggalMasuk;
        public long tanggalExpiry;

        public Batch(long id, long varianId, String varianNama, String kode, long qtyAwal,
                     long qtySisa, long hppPerDasar, long hppTotal, long hppTerpakai,
                     long tanggalMasuk, long tanggalExpiry) {
            this.id = id;
            this.varianId = varianId;
            this.varianNama = varianNama == null ? "" : varianNama;
            this.kode = kode == null ? "" : kode;
            this.qtyAwal = qtyAwal;
            this.qtySisa = qtySisa;
            this.hppPerDasar = hppPerDasar;
            this.hppTotal = hppTotal;
            this.hppTerpakai = hppTerpakai;
            this.tanggalMasuk = tanggalMasuk;
            this.tanggalExpiry = tanggalExpiry;
        }

        public long nilaiSisa() {
            return Math.max(0, hppTotal - hppTerpakai);
        }
    }

    public static class Pelanggan {
        public long id;
        public String nama;
        public String telepon;
        public String catatan;

        public Pelanggan(long id, String nama, String telepon, String catatan) {
            this.id = id;
            this.nama = nama == null ? "" : nama;
            this.telepon = telepon == null ? "" : telepon;
            this.catatan = catatan == null ? "" : catatan;
        }
    }

    public static class Supplier {
        public long id;
        public String nama;
        public String telepon;
        public String catatan;

        public Supplier(long id, String nama, String telepon, String catatan) {
            this.id = id;
            this.nama = nama == null ? "" : nama;
            this.telepon = telepon == null ? "" : telepon;
            this.catatan = catatan == null ? "" : catatan;
        }
    }

    public static class Penjualan {
        public long id;
        public String nomor;
        public String pelangganNama;
        public long tanggal;
        public long total;
        public long dibayar;
        public String dompetNama;
        public boolean voided;
        public boolean retur;

        public Penjualan(long id, String nomor, String pelangganNama, long tanggal,
                         long total, long dibayar, String dompetNama, int voided, int retur) {
            this.id = id;
            this.nomor = nomor == null ? "" : nomor;
            this.pelangganNama = pelangganNama == null || pelangganNama.isEmpty() ? "Umum" : pelangganNama;
            this.tanggal = tanggal;
            this.total = total;
            this.dibayar = dibayar;
            this.dompetNama = dompetNama == null ? "" : dompetNama;
            this.voided = voided != 0;
            this.retur = retur != 0;
        }

        public long sisa() {
            return Math.max(0, total - dibayar);
        }
    }

    public static class Pembelian {
        public long id;
        public String nomor;
        public String supplierNama;
        public long tanggal;
        public long total;
        public long dibayar;
        public String dompetNama;
        public boolean voided;
        public boolean retur;

        public Pembelian(long id, String nomor, String supplierNama, long tanggal,
                         long total, long dibayar, String dompetNama, int voided, int retur) {
            this.id = id;
            this.nomor = nomor == null ? "" : nomor;
            this.supplierNama = supplierNama == null || supplierNama.isEmpty() ? "Tanpa supplier" : supplierNama;
            this.tanggal = tanggal;
            this.total = total;
            this.dibayar = dibayar;
            this.dompetNama = dompetNama == null ? "" : dompetNama;
            this.voided = voided != 0;
            this.retur = retur != 0;
        }

        public long sisa() {
            return Math.max(0, total - dibayar);
        }
    }

    public static class ItemJual {
        public long varianId;
        public long satuanId;
        public String varianNama;
        public String satuanNama;
        public long qty;
        public long faktor;
        public long qtyDasar;
        public long hargaSatuan;
        public long subtotal;
        public long hppTotal;
        public List<Long> serialIds = new ArrayList<>();

        public ItemJual(long varianId, long satuanId, String varianNama, String satuanNama,
                        long qty, long faktor, long hargaSatuan) {
            this.varianId = varianId;
            this.satuanId = satuanId;
            this.varianNama = varianNama == null ? "" : varianNama;
            this.satuanNama = satuanNama == null ? "" : satuanNama;
            this.qty = qty;
            this.faktor = Math.max(1, faktor);
            this.qtyDasar = qty * this.faktor;
            this.hargaSatuan = hargaSatuan;
            this.subtotal = qty * hargaSatuan;
        }
    }

    public static class ItemBeli {
        public long varianId;
        public long satuanId;
        public String varianNama;
        public String satuanNama;
        public long qty;
        public long faktor;
        public long qtyDasar;
        public long hargaSatuan;
        public long subtotal;
        public long tanggalExpiry;
        public String kodeBatch;
        public List<String> serials = new ArrayList<>();

        public ItemBeli(long varianId, long satuanId, String varianNama, String satuanNama,
                        long qty, long faktor, long hargaSatuan, long tanggalExpiry, String kodeBatch) {
            this.varianId = varianId;
            this.satuanId = satuanId;
            this.varianNama = varianNama == null ? "" : varianNama;
            this.satuanNama = satuanNama == null ? "" : satuanNama;
            this.qty = qty;
            this.faktor = Math.max(1, faktor);
            this.qtyDasar = qty * this.faktor;
            this.hargaSatuan = hargaSatuan;
            this.subtotal = qty * hargaSatuan;
            this.tanggalExpiry = tanggalExpiry;
            this.kodeBatch = kodeBatch == null ? "" : kodeBatch;
        }
    }

    public static class Ringkasan {
        public long kas;
        public long nilaiStok;
        public long piutang;
        public long utang;
        public long modalDisetor;
        public long prive;
        public long penjualanHariIni;
        public long penjualanBulanIni;
        public long labaKotorBulanIni;
        public long labaBersihBulanIni;
        public long arusKasBulanIni;
        public long asetBersih;

        public long totalKekayaan(long saldoPribadi) {
            return saldoPribadi + asetBersih;
        }
    }

    public static class ItemStruk {
        public String varianNama;
        public String satuanNama;
        public long qty;
        public long hargaSatuan;
        public long subtotal;

        public ItemStruk(String varianNama, String satuanNama, long qty, long hargaSatuan, long subtotal) {
            this.varianNama = varianNama == null ? "" : varianNama;
            this.satuanNama = satuanNama == null ? "" : satuanNama;
            this.qty = qty;
            this.hargaSatuan = hargaSatuan;
            this.subtotal = subtotal;
        }
    }

    public static class PenjualanDetail {
        public Penjualan penjualan;
        public List<ItemStruk> items = new ArrayList<>();
    }

    public static class PenjualanVarian {
        public long varianId;
        public String produkNama;
        public String varianNama;
        public long qtyDasar;
        public long omzet;
        public long hpp;
        public String satuanDasar;

        public PenjualanVarian(long varianId, String produkNama, String varianNama,
                               long qtyDasar, long omzet, long hpp, String satuanDasar) {
            this.varianId = varianId;
            this.produkNama = produkNama == null ? "" : produkNama;
            this.varianNama = varianNama == null ? "" : varianNama;
            this.qtyDasar = qtyDasar;
            this.omzet = omzet;
            this.hpp = hpp;
            this.satuanDasar = satuanDasar == null ? "" : satuanDasar;
        }

        public long labaKotor() {
            return omzet - hpp;
        }
    }

    public static class StokBaris {
        public long varianId;
        public String produkNama;
        public String varianNama;
        public String satuan;
        public long qty;
        public long nilai;
        public long stokMinimum;

        public StokBaris(long varianId, String produkNama, String varianNama, String satuan,
                         long qty, long nilai, long stokMinimum) {
            this.varianId = varianId;
            this.produkNama = produkNama == null ? "" : produkNama;
            this.varianNama = varianNama == null ? "" : varianNama;
            this.satuan = satuan == null ? "" : satuan;
            this.qty = qty;
            this.nilai = nilai;
            this.stokMinimum = stokMinimum;
        }

        public boolean rendah() {
            return qty <= stokMinimum;
        }
    }

    public static class Bon {
        public long id;
        public String arah; // piutang / utang
        public String nama;
        public String nomor;
        public long tanggal;
        public long total;
        public long dibayar;

        public Bon(long id, String arah, String nama, String nomor, long tanggal,
                   long total, long dibayar) {
            this.id = id;
            this.arah = arah;
            this.nama = nama == null || nama.isEmpty() ? "Umum" : nama;
            this.nomor = nomor == null ? "" : nomor;
            this.tanggal = tanggal;
            this.total = total;
            this.dibayar = dibayar;
        }

        public long sisa() {
            return Math.max(0, total - dibayar);
        }
    }
}