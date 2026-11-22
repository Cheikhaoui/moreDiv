package com.morediv.portfolio;

import com.morediv.shared.ApiErrors;
import com.morediv.statement.StatementDocument;
import com.morediv.statement.StatementReaderUnavailableException;
import com.morediv.statement.UnsupportedDocumentException;
import jakarta.validation.Valid;
import java.io.IOException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/portfolios/{portfolioId}/imports")
class ImportController {

    private final ImportService service;

    ImportController(ImportService service) {
        this.service = service;
    }

    /** Step 1: upload a document; returns the trades found, for review. Saves nothing. */
    @PostMapping(path = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    ImportPreviewResponse preview(@PathVariable long portfolioId, @RequestParam("file") MultipartFile file) throws IOException {
        return service.preview(portfolioId,
                new StatementDocument(file.getOriginalFilename(), file.getContentType(), file.getBytes()));
    }

    /** Step 2: save the confirmed rows, all or nothing. */
    @PostMapping
    ImportResponse commit(@PathVariable long portfolioId, @Valid @RequestBody ImportRequest request) {
        return service.commit(portfolioId, request);
    }

    @ExceptionHandler(UnsupportedDocumentException.class)
    ErrorResponseException unreadable(UnsupportedDocumentException e) {
        return ApiErrors.invalid("file", e.getMessage());
    }

    @ExceptionHandler(StatementReaderUnavailableException.class)
    ProblemDetail unavailable(StatementReaderUnavailableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }
}
