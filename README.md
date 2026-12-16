# Si Pintar

Aplikasi asisten belajar berbasis AI untuk mahasiswa. Tanya materi kuliah, kerjakan kuis pilihan ganda buatan AI, dan jaga kebiasaan belajar lewat XP, streak, misi harian, lencana, dan liga mingguan. Pengingat dikirim lewat email (Gmail), bukan notifikasi push.

| Bagian | Teknologi |
|---|---|
| Aplikasi Android | Kotlin, Jetpack Compose (Material 3), Navigation Compose, Retrofit, DataStore |
| Backend | Python FastAPI, SQLAlchemy, Alembic, APScheduler |
| AI | Groq API (`openai/gpt-oss-120b`, structured outputs untuk kuis) |
| Database | MySQL 8 (Docker Compose) |
| Email | Gmail SMTP dengan App Password |

## Struktur

```
app/                 Aplikasi Android
backend/             FastAPI + MySQL + Groq + Gmail (lihat backend/README.md)
docs/API.md          Kontrak API antara aplikasi dan backend
```

## Menjalankan

1. **Backend**: ikuti `backend/README.md` (jalankan MySQL dengan `docker compose up -d`, isi `.env` dengan `GROQ_API_KEY`, `GMAIL_ADDRESS`, `GMAIL_APP_PASSWORD`, lalu jalankan server di port 8000 dengan host `0.0.0.0`).
2. **Aplikasi**: buka folder ini di Android Studio, jalankan konfigurasi `app` di emulator. Build debug memanggil `http://10.0.2.2:8000/`, yaitu alamat komputer host dari dalam emulator.
   Untuk HP fisik, ganti `API_BASE_URL` debug di `app/build.gradle.kts` ke IP lokal komputer, lalu tambahkan IP itu ke `app/src/main/res/xml/network_security_config.xml`.

## Fitur

**Utama**
- **AI Chat per topik**: jawaban dalam Bahasa Indonesia dengan format markdown, pertanyaan lanjutan, tombol "Lebih sederhana" dan "Beri contoh".
- **Pilihan topik**: Pemrograman, Basis Data, Jaringan Komputer, Sistem Informasi, Struktur Data, Kecerdasan Buatan. Topik menjadi konteks percakapan dan kuis.
- **AI Quiz Generator**: pilih kesulitan (mudah, sedang, sulit), jumlah soal (5, 10, 15), dan fokus materi opsional. Umpan balik langsung per soal ala Duolingo, lengkap dengan kunci dan pembahasan. Skor dihitung ulang di server.

**Pendukung**
- **Riwayat percakapan** yang bisa dibuka dan dilanjutkan.
- **Riwayat hasil kuis** dengan skor, topik, dan pembahasan tiap soal.

**Gamifikasi (terinspirasi Duolingo)**
- XP dan level, target XP harian, streak dengan pelindung streak, tiga misi harian, sepuluh lencana, liga mingguan.

**Email sebagai pengganti notifikasi push**
- Kode verifikasi masuk (tanpa kata sandi), pengingat streak pada jam pilihan, rangkuman hasil kuis, dan laporan mingguan. Setiap jenis email bisa dimatikan dari Profil atau tautan berhenti berlangganan.

## Desain

Gaya visual mengambil palet dan karakter [Atlas Capture](https://www.atlascapture.io) (latar krem `#FFFEF5`, tinta ungu tua `#2F173F`, aksen ungu `#C095F1`, kuning `#FBB811`, oranye `#FA530F`, gradien bertekstur grain, stiker miring, tombol pil) dipadukan dengan kerapian Apple (judul besar, daftar berkelompok, kontrol tersegmentasi, tab bar mengambang). Font: Be Vietnam Pro (lisensi OFL), juga dipakai Atlas Capture. Mendukung mode gelap.
