package com.example.news;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/writer")
public class WriterAgentController {

    private final WriterAgentService writerAgentService;

    public WriterAgentController(WriterAgentService writerAgentService) {
        this.writerAgentService = writerAgentService;
    }

    @PostMapping(path = "/refine", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, String>> refine(@RequestBody Map<String, String> body) {
        try {
            String url = body.getOrDefault("url", "");
            String updatedTitle = body.getOrDefault("updated_title", body.getOrDefault("updatedTitle", ""));
            String updatedContent = body.getOrDefault("updated_content", body.getOrDefault("updatedContent", ""));
            String result = writerAgentService.refineArticle(url, updatedTitle, updatedContent);
            Map<String, String> res = new HashMap<>();
            res.put("final_title", updatedTitle);
            res.put("final_content", result);
            return ResponseEntity.ok(res);
        } catch (Exception ex) {
            Map<String, String> err = new HashMap<>();
            err.put("error", "upstream_error");
            err.put("message", ex.getMessage() == null ? "unknown" : ex.getMessage());
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(err);
        }
    }
}
