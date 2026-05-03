package com.example.demo;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/weather")
public class WeatherController {

    @Autowired
    private WeatherService weatherService;

    @GetMapping("/tmax")
    public ResponseEntity<?> getTmax(@RequestParam String airport, @RequestParam String date) {
        try {
            WeatherService.WeatherResult result = weatherService.getMaxTemperature(airport, date);
            return ResponseEntity.ok(result);
        } catch (Exception e) {
            e.printStackTrace();
            String msg = e.getMessage() != null ? e.getMessage() : e.getClass().getName();
            return ResponseEntity.badRequest().body(Map.of("error", msg));
        }
    }
}
