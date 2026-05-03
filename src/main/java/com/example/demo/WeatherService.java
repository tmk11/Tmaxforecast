package com.example.demo;

import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@Service
public class WeatherService {

    private final RestClient restClient = RestClient.create();

    public WeatherResult getMaxTemperature(String airportCode, String dateStr) {
        // 1. Get Lat/Lon from Open-Meteo Geocoding
        String geoUrl = "https://geocoding-api.open-meteo.com/v1/search?name=" + airportCode;
        Map<String, Object> geoResponse = restClient.get()
                .uri(geoUrl)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});

        List<Map<String, Object>> results = (List<Map<String, Object>>) geoResponse.get("results");
        if (results == null || results.isEmpty()) {
            throw new RuntimeException("Không tìm thấy địa điểm cho mã: " + airportCode);
        }
        
        Map<String, Object> firstResult = results.get(0);
        double lat = ((Number) firstResult.get("latitude")).doubleValue();
        double lon = ((Number) firstResult.get("longitude")).doubleValue();
        String locationName = (String) firstResult.get("name");

        // 2. Call Open-Meteo Weather API
        LocalDate targetDate = LocalDate.parse(dateStr, DateTimeFormatter.ofPattern("ddMMyyyy"));
        LocalDate today = LocalDate.now();

        String baseUrl;
        String modelsParam;

        if (targetDate.isBefore(today)) {
            baseUrl = "https://archive-api.open-meteo.com/v1/archive";
            modelsParam = "best_match,era5_seamless,era5_land,cerra";
        } else {
            baseUrl = "https://api.open-meteo.com/v1/forecast";
            modelsParam = "best_match,ukmo_seamless,ukmo_global_deterministic_10km,ecmwf_ifs,ecmwf_ifs025,ecmwf_aifs025_single,bom_access_global,cma_grapes_global,gfs_seamless,gfs_global,gfs_hrrr,gfs_graphcast025,ncep_aigfs025,ncep_hgefs025_ensemble_mean,gem_seamless,gem_global,gem_regional,gem_hrdps_continental,icon_seamless,icon_global,icon_eu,icon_d2,dmi_harmonie_arome_europe,dmi_seamless,knmi_harmonie_arome_europe,knmi_seamless,meteofrance_arome_france_hd,meteofrance_arome_france,meteofrance_arpege_world,meteofrance_seamless,meteofrance_arpege_europe,jma_gsm,jma_seamless,kma_seamless,kma_gdps,italia_meteo_arpae_icon_2i,meteoswiss_icon_seamless,meteoswiss_icon_ch1,meteoswiss_icon_ch2,metno_seamless,geosphere_seamless,geosphere_arome_austria";
        }

        String targetDateStr = targetDate.toString(); // YYYY-MM-DD
        
        String weatherUrl = String.format("%s?latitude=%s&longitude=%s&start_date=%s&end_date=%s&daily=temperature_2m_max&models=%s&timezone=auto", 
                baseUrl, lat, lon, targetDateStr, targetDateStr, modelsParam);

        try {
            System.out.println("--- OPEN-METEO API REQUEST ---");
            System.out.println("URL: " + weatherUrl);
            System.out.println("------------------------------");
        } catch (Exception e) { }

        Map<String, Object> weatherResponse = restClient.get()
                .uri(weatherUrl)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});

        try {
            System.out.println("--- OPEN-METEO API RESPONSE ---");
            System.out.println(weatherResponse.toString());
            System.out.println("-------------------------------");
        } catch (Exception e) { }

        // 3. Parse JSON and find Max Temp
        Map<String, Object> daily = (Map<String, Object>) weatherResponse.get("daily");
        if (daily == null) {
            throw new RuntimeException("Phản hồi từ Open-Meteo không chứa dữ liệu 'daily'.");
        }

        java.util.Map<String, Double> maxTempsByModel = new java.util.LinkedHashMap<>();
        
        for (Map.Entry<String, Object> entry : daily.entrySet()) {
            if (entry.getKey().startsWith("temperature_2m_max")) {
                List<Number> temps = (List<Number>) entry.getValue();
                if (temps != null && !temps.isEmpty() && temps.get(0) != null) {
                    double maxTempC = temps.get(0).doubleValue();
                    maxTempC = Math.round(maxTempC * 10.0) / 10.0;
                    String modelName = entry.getKey().replace("temperature_2m_max", "");
                    if (modelName.startsWith("_")) {
                        modelName = modelName.substring(1);
                    }
                    if (modelName.isEmpty()) modelName = "default";
                    maxTempsByModel.put(modelName, maxTempC);
                }
            }
        }

        // 4. Call Meteoblue API
        try {
            String apiKey = System.getenv("METEOBLUE_API_KEY");
            if (apiKey == null || apiKey.isEmpty()) {
                System.out.println("WARNING: METEOBLUE_API_KEY environment variable is not set!");
                apiKey = ""; // Tránh null pointer, API phía server sẽ trả lỗi 4xx
            }
            String meteoblueUrl = String.format("https://my.meteoblue.com/packages/basic-day?lat=%s&lon=%s&apikey=%s&format=json", lat, lon, apiKey);
            System.out.println("--- METEOBLUE API REQUEST ---");
            System.out.println("URL: " + meteoblueUrl);
            
            Map<String, Object> mbResponse = restClient.get()
                    .uri(meteoblueUrl)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            if (mbResponse != null && mbResponse.containsKey("data_day")) {
                Map<String, Object> dataDay = (Map<String, Object>) mbResponse.get("data_day");
                List<String> times = (List<String>) dataDay.get("time");
                List<Number> tempsMax = (List<Number>) dataDay.get("temperature_max");

                if (times != null && tempsMax != null) {
                    for (int i = 0; i < times.size(); i++) {
                        if (targetDateStr.equals(times.get(i)) && i < tempsMax.size() && tempsMax.get(i) != null) {
                            double mbMaxTemp = tempsMax.get(i).doubleValue();
                            maxTempsByModel.put("meteoblue_basic", Math.round(mbMaxTemp * 10.0) / 10.0);
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("Lỗi khi lấy dữ liệu Meteoblue: " + e.getMessage());
        }

        // 5. Call AviationWeather METAR API
        try {
            // Lấy bbox quanh tọa độ (±0.5 độ, khoảng 50km)
            double latMin = lat - 0.5;
            double lonMin = lon - 0.5;
            double latMax = lat + 0.5;
            double lonMax = lon + 0.5;
            
            String metarUrl = String.format(java.util.Locale.US, 
                "https://aviationweather.gov/api/data/metar?bbox=%.3f,%.3f,%.3f,%.3f&format=json",
                latMin, lonMin, latMax, lonMax);
            
            System.out.println("--- METAR API REQUEST ---");
            System.out.println("URL: " + metarUrl);

            List<Map<String, Object>> metarResponse = restClient.get()
                    .uri(metarUrl)
                    .retrieve()
                    .body(new ParameterizedTypeReference<>() {});

            if (metarResponse != null && !metarResponse.isEmpty()) {
                // Có thể có nhiều trạm, tìm trạm gần nhất
                Map<String, Object> closestStation = null;
                double minDistance = Double.MAX_VALUE;

                for (Map<String, Object> station : metarResponse) {
                    if (station.get("temp") != null) {
                        double stLat = ((Number) station.get("lat")).doubleValue();
                        double stLon = ((Number) station.get("lon")).doubleValue();
                        // Tính khoảng cách xấp xỉ
                        double dist = Math.pow(stLat - lat, 2) + Math.pow(stLon - lon, 2);
                        if (dist < minDistance) {
                            minDistance = dist;
                            closestStation = station;
                        }
                    }
                }

                if (closestStation != null) {
                    double metarTemp = ((Number) closestStation.get("temp")).doubleValue();
                    String icao = (String) closestStation.get("icaoId");
                    maxTempsByModel.put("metar_latest (" + icao + ")", Math.round(metarTemp * 10.0) / 10.0);
                }
            }
        } catch (Exception e) {
            System.out.println("Lỗi khi lấy dữ liệu METAR: " + e.getMessage());
        }

        if (maxTempsByModel.isEmpty()) {
            throw new RuntimeException("Không có dữ liệu nhiệt độ cho ngày: " + targetDateStr);
        }

        // 6. Tính toán Dự đoán Tmax (Consensus)
        double totalWeight = 0.0;
        double weightedSum = 0.0;
        for (Map.Entry<String, Double> entry : maxTempsByModel.entrySet()) {
            String mName = entry.getKey().toLowerCase();
            if (mName.contains("metar")) continue; // Bỏ qua metar

            double weight = 1.0;
            // Thuật toán gán trọng số: Ưu tiên mô hình khu vực độ phân giải cao
            if (mName.contains("best_match")) {
                weight = 3.0; // AI tổng hợp tốt nhất
            } else if (mName.matches(".*(hrrr|d2|eu|hd|arome|regional|hrdps|ch1|ch2|2i|arpege_europe).*")) {
                weight = 2.5; // Ưu tiên rất cao cho mô hình khu vực (Regional) độ phân giải lớn
            } else if (mName.contains("ecmwf") || mName.contains("meteoblue")) {
                weight = 2.0; // Mô hình chất lượng cao
            } else if (mName.contains("global") || mName.contains("seamless") || mName.contains("icon") || mName.contains("gfs") || mName.contains("ukmo")) {
                weight = 1.5; // Các mô hình toàn cầu (Global) độ phân giải thấp hơn
            }
            
            weightedSum += entry.getValue() * weight;
            totalWeight += weight;
        }
        
        Double predictedTemp = null;
        if (totalWeight > 0) {
            predictedTemp = Math.round((weightedSum / totalWeight) * 10.0) / 10.0;
        }

        return new WeatherResult(locationName, targetDateStr, maxTempsByModel, predictedTemp);
    }

    public record WeatherResult(String location, String date, java.util.Map<String, Double> maxTemps, Double predictedMaxTemp) {}
}
