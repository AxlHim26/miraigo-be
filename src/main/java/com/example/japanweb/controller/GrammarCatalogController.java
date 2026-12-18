package com.example.japanweb.controller;

import com.example.japanweb.dto.common.ApiResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/grammar")
@RequiredArgsConstructor
public class GrammarCatalogController {
    private final JdbcTemplate db;
    private final ObjectMapper mapper;
    @GetMapping("/catalog")
    public ApiResponse<?> catalog() throws Exception {
        var source=mapper.readTree(new ClassPathResource("study/catalog.json").getInputStream());
        var points=db.query("SELECT content::text FROM learning_resources WHERE source='PACKAGED' AND skill='GRAMMAR' AND owner_id IS NULL ORDER BY resource_key",(rs,i)-> {
            try { return mapper.readTree(rs.getString(1)); }
            catch (java.io.IOException e) { throw new IllegalStateException(e); }
        });
        return ApiResponse.success(Map.of("levels",source.path("levels"),"points",points));
    }
}
