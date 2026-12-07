package com.orthonik.backend.modules.transaction.controller;

import com.orthonik.backend.modules.identity.security.UserDetailsImpl;
import com.orthonik.backend.modules.transaction.dto.StatementSummary;
import com.orthonik.backend.modules.transaction.service.StatementService;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1/statements")
@RequiredArgsConstructor
public class StatementController {

    private final StatementService statementService;

    @GetMapping
    public void download(
            @AuthenticationPrincipal UserDetailsImpl principal,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam String currency,
            @RequestParam String format,
            HttpServletResponse response) throws IOException {
        // Validation happens here, before any byte is written, so errors still come back as JSON.
        StatementSummary summary = statementService.prepare(principal.getId(), from, to, currency, format);

        response.setContentType(summary.contentType());
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION,
                ContentDisposition.attachment().filename(summary.fileName()).build().toString());
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");

        statementService.write(summary, response.getOutputStream());
    }
}