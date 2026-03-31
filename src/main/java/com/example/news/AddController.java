package com.example.news;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api")
public class AddController {

    @GetMapping("/add")
    public Map<String, Object> add(@RequestParam("a") double a, @RequestParam("b") double b) {
        Map<String, Object> res = new HashMap<>();
        res.put("a", a);
        res.put("b", b);
        res.put("sum", a + b);
        return res;
    }

    @PostMapping(path = "/add", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> addPost(@RequestBody Map<String, Number> body) {
        double a = body.getOrDefault("a", 0).doubleValue();
        double b = body.getOrDefault("b", 0).doubleValue();
        Map<String, Object> res = new HashMap<>();
        res.put("a", a);
        res.put("b", b);
        res.put("sum", a + b);
        return res;
    }
}
