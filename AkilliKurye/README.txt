AKILLI KURYE — Android kaynak proje, v0.2

Android Studio ile AkilliKurye klasörünü açın. JDK 17, Android SDK 35 ve dahil edilen Gradle 8.9 Wrapper kullanılır. Paket kimliği tr.akillikurye, hedef API 35 ve versionCode 2'dir. Ana depodaki GitHub Actions iş akışı her push'ta, pull request'te veya elle başlatıldığında debug APK üretir; APK Actions çalışma sayfasında 30 gün saklanır.

Kullanım:
1. Ekran taramasını başlatın ve Android ekran paylaşımı iznini onaylayın.
2. Aras Prod teslimat ekranında kartları yavaşça kaydırın; OCR satır ve bounding box konumlarını kullanarak kartları ayırır.
3. Taramayı durdurduktan sonra sarı manuel kontrol uyarısı bulunan teslimatları doğrulayın. Ad, adres, Aras durak numarası, kat, daire, blok ve parça sayısı karttan çıkarılır; belirsiz alanlar elle düzenlenebilir.
4. Konum izni verin ve "Konumları bul ve rotayı hesapla" düğmesine basın. Adres koordinatları cihazda saklanır. Kuş uçuşu Nearest Neighbor + 2-opt sırası ve OSRM yol geometrisi haritada ayrı çizgilerle gösterilir.
5. Eksik/şüpheli konum için haritadan durağı seçin, haritada doğru noktaya dokunun. Teslimat tamamlandığında "Teslim edildi" ile kalan rotadan çıkarın; yeni GPS konumundan yeniden hesaplayın.

Kayıtlar uygulamanın yerel SharedPreferences alanında tutulur. Tekrarlanan OCR taramaları durak numarası ve normalize edilmiş müşteri/adres/birim/parça bilgisiyle ayıklanır; farklı müşteriler korunur. Aynı bina ve bloktaki teslimatlar tek fiziksel durak altında gösterilir. Rota en fazla 300 fiziksel durak kabul eder; OSRM sorguları servis sınırları için 50 koordinatlık parçalara ayrılır ve istekler arasında beklenir.

Gizlilik ve servis notları:
- Geocoding sorguları müşteri adını, daireyi, katı ve blok bilgisini çıkarır. OSRM'e yalnızca koordinatlar gönderilir; müşteri ve daire bilgileri cihazdan harita servisine gönderilmez.
- Harita OpenStreetMap döşemelerini, yol geometrisi OSRM kamu servis uç noktasını kullanır. Bu servisler ağ bağlantısı ve kullanılabilirlik gerektirir, SLA sağlamaz. Yol servisine erişilemezse kuş uçuşu rota açıkça etiketlenir. Uygun üretim kullanımı için kendi barındırılan/kurumsal servis yapılandırılmalıdır.
- OCR kart sınırı ve alan ayrıştırması sezgiseldir; kayıtları teslimattan önce kontrol edin. GPS başlangıç konumu son bilinen, en fazla 5 dakikalık konum olmalıdır. Geocoder sonuçları ve sokak koordinatlarını haritada doğrulayın.
- Harita ve navigasyon yönlendirmesi yalnızca koordinat veya müşteri/daire içermeyen adres kullanır. Adres değiştiğinde önbellekteki koordinat ve rota geçersiz kılınır.
- CI tarafından üretilen APK debug imzası kullanır. Depoda mevcut bir release imzalama anahtarı bulunmadığından, yükleme imza sürekliliği için özgün release keystore ve parolaları güvenli GitHub Secrets üzerinden ayrıca yapılandırılmalıdır. Debug APK mevcut üretim imzasıyla güncelleme olarak kurulamaz.

Yalnızca Aras Prod kullanımı için yetkiniz olan verileri işleyin; ekran yakalama engellerini aşmayın.
