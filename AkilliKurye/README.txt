AKILLI KURYE — Android kaynak proje, v0.3

Android Studio ile AkilliKurye klasörünü açın. JDK 17, Android SDK 35 ve dahil edilen Gradle 8.9 Wrapper kullanılır. Paket kimliği tr.akillikurye, hedef API 35 ve versionCode 3'tür. GitHub Actions, sentetik OCR sözleşme testlerini çalıştırıp debug APK üretir.

OCR:
- Sistem ekran paylaşımı seçicisinde yalnızca Aras Prod uygulamasını seçin. Uygulama Android'in tek-uygulama ekran paylaşımını kullanır; OCR, ekran metnini bütünüyle ayrıştırmaz. Görüntüdeki açık yeşil kartlar tespit edilip her kart ayrı kırpılır.
- Ekran kenarına taşan kartlar atlanır; her kırpımda tek Teslimat etiketi ve sol sütunda tek durak numarası doğrulanmadan kayıt oluşmaz. Müşteri, adres ve parça bilgileri kart içindeki OCR bounding box konumlarından ayrılır.
- Aynı orijinal durak numarası ikinci kez okunursa yeni kayıt açılmaz. Birden çok karede daha eksiksiz alanlar varsa manuel inceleme bekleyen kayıt güncellenir.
- Eksik veya kart içi konumsal eşleşmesi belirsiz alanlar Manuel Kontrol listesine alınır ve rotaya giremez. Tarama sayacı yalnızca kart/etiket/durak numarası doğrulanan benzersiz durakları sayar. Taramayı durdurmak MediaProjection servisini, virtual display'i ve OCR kaynaklarını kapatır.

Rota ve konum:
- Kat/daire ayrı saklanır; sokak ve kapı numaraları adres metninde korunur.
- Geocoder sonucu koordinat önbelleğine alınır ama doğrulanmış sayılmaz. Harita üzerindeki durağı seçip doğru noktaya dokunarak koordinatı onaylamadan durak rotaya eklenmez.
- Doğrulanmış kayıtlar Nearest Neighbor + 2-opt ve OSRM yol geometrisiyle hesaplanır. Mavi çizgi gerçek yol, kesikli çizgi kuş uçuşu çizgidir.
- İsim, daire ve kat harita/yol servislerine gönderilmez. OCR ve teslimat verileri cihazda tutulur; OSRM'e yalnızca koordinatlar gider.

CI, Android 15 (API 35) için 30 gün süreli debug APK artifact'i yayımlar. Depoda release keystore bulunmadığından bu APK, mevcut üretim imzasıyla güncelleme olarak kurulamaz; özgün imza anahtarı güvenli GitHub Secrets ile ayrıca sağlanmalıdır.

OCR sezgiseldir. Teslimattan önce Manuel Kontrol listesindeki alanları doğrulayın. Yalnızca kullanımına yetkili olduğunuz Aras Prod ekranını paylaşın; ekran yakalama kısıtlamalarını aşmayın.
