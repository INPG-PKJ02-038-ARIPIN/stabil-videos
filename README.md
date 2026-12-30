# Stabil Video

Stabilkan rekaman dari kamera di Android atau Windows. Aplikasi mengolah video secara lokal dengan OpenCV dan NumPy.

## Android

Unduh **StabilVideo.apk** dan **SHA256SUMS.txt** dari [GitHub Releases](https://github.com/INPG-PKJ02-038-ARIPIN/stabil-videos/releases). Gunakan rilis yang cocok dengan perangkat Android ARM. Artefak Actions bertanda **UNSIGNED** adalah bahan untuk pengelola dan tidak dapat dipasang langsung.

1. Buka APK. Jika Google Play Protect meminta pemindaian, pilih **Pindai aplikasi** dan tunggu hasilnya. Jika statusnya berbahaya atau diblokir, hentikan pemasangan dan laporkan pesan lengkapnya. Biarkan Play Protect aktif.
2. Buka **Stabil Video → Pilih video** dan pilih satu rekaman. Proses berlangsung di perangkat.
3. Pada Android 10 ke atas, buka **Movies/Stabil** untuk melihat hasilnya. Android 7–9 menggunakan folder Movies milik aplikasi.

Versi 1.0 dari Actions menggunakan tanda tangan debug. Bila versi itu *sudah terpasang*, salin dahulu video di penyimpanan khusus aplikasi sebelum menghapus versi debug dan memasang rilis resmi. Android tidak mengizinkan pembaruan langsung dengan sertifikat berbeda. Bila instalasi lama tidak pernah selesai, tidak ada aplikasi lama yang perlu dihapus.

### Verifikasi

Paket Android menggunakan ID `com.lukris.stabil`. Cocokkan sidik jari sertifikat dengan [acuan SHA-256](android/release-cert.sha256).

```sh
sha256sum -c SHA256SUMS.txt
apksigner verify --verbose --print-certs StabilVideo.apk
```

APK di GitHub adalah distribusi langsung. Pemeriksaan Play Protect dapat tetap muncul, termasuk untuk aplikasi baru yang ditandatangani. [Pelajari cara kerja Google Play Protect](https://support.google.com/googleplay/answer/2812853?hl=id).

## Privasi

Android meminta akses melalui pemilih berkas sistem. Aplikasi tidak meminta izin Internet, SMS, aksesibilitas, kontak, atau akses seluruh galeri. Video terpilih diproses lokal dan hasil disimpan sebagai MP4. Ketika pengguna memilih Putar hasil, aplikasi pemutar mendapat akses baca ke video hasil. Pemindaian Play Protect dikelola oleh Android.

## Windows dan GitHub Actions

Untuk Windows, buka [Build APK dan EXE](https://github.com/INPG-PKJ02-038-ARIPIN/stabil-videos/actions/workflows/build.yml) dan unduh artefak **StabilVideo-EXE**. Buka StabilVideo.exe, lalu pilih video. Hasilnya tersimpan sebagai nama_stabil.mp4.

Pengolahan lewat folder `videos/` menggunakan layanan GitHub Actions yang terpisah. **Repo ini publik.** Siapa pun dapat melihat video yang diunggah ke repo. Gunakan aplikasi lokal untuk rekaman pribadi.

## Pengelola rilis

Workflow membuat paket release tanpa kunci privat. Cocokkan commit dan digest artefak sebelum menandatangani. Siapkan Android SDK Build Tools di PATH. Simpan keystore PKCS12 dan berkas kata sandi di luar folder repo dengan akses terbatas.

```sh
export STABIL_KEYSTORE_FILE=/secure/stabil-video.p12
export STABIL_PASSWORD_FILE=/secure/stabil-video.pass
scripts/sign-release.sh app-release-unsigned.apk dist
```

Skrip memeriksa identitas aplikasi, izin, mode debug, kedua ABI, skema tanda tangan APK v2/v3 dan sertifikat yang dipatok. Terbitkan hanya APK yang lolos dan file checksum. Pertahankan kunci yang sama untuk versi selanjutnya dan naikkan versionCode setiap rilis. Simpan cadangan kunci dan kata sandinya secara terpisah.
