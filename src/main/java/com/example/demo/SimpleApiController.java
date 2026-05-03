package com.example.demo;

import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api")
public class SimpleApiController {

    @GetMapping("/ping")
    public Map<String, Object> ping() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("status", "ok");
        result.put("service", "demo");
        return result;
    }

    @GetMapping("/hello")
    public Map<String, String> hello(@RequestParam(defaultValue = "ban") String name) {
        return Map.of("message", "Xin chao, " + name + "!");
    }

    @GetMapping("/time")
    public Map<String, String> time() {
        return Map.of("serverTime", OffsetDateTime.now().toString());
    }

    @GetMapping("/sum")
    public Map<String, Integer> sum(@RequestParam int a, @RequestParam int b) {
        return Map.of("a", a, "b", b, "sum", a + b);
    }

    @PostMapping("/echo")
    public ResponseEntity<Map<String, String>> echo(@RequestBody EchoRequest body) {
        if (body == null || body.message() == null || body.message().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "message is required"));
        }
        return ResponseEntity.ok(Map.of("echo", body.message()));
    }

    public record EchoRequest(String message) {
    }
}
