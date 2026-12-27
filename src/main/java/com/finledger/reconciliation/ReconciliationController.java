package com.finledger.reconciliation;

import com.finledger.common.ApiException;
import com.finledger.common.DateRange;
import com.finledger.common.PageResponse;
import com.finledger.reconciliation.ReconciliationDtos.*;
import com.finledger.security.AppPrincipal;
import jakarta.validation.Valid;
import java.io.IOException;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

/** Administrator-only (all paths are under /api/admin). */
@RestController
@RequestMapping("/api/admin/reconciliation")
class ReconciliationController {
    private final ReconciliationService service;

    ReconciliationController(ReconciliationService service) { this.service = service; }

    @PostMapping(value = "/runs", consumes = "multipart/form-data")
    @ResponseStatus(HttpStatus.CREATED)
    RunView upload(@AuthenticationPrincipal AppPrincipal me, @RequestParam("file") MultipartFile file,
                   @RequestParam(defaultValue = "false") boolean reprocess) throws IOException {
        String name = file.getOriginalFilename();
        if (name != null && !name.toLowerCase().endsWith(".csv")) {
            throw ApiException.badRequest("INVALID_FILE", "Upload a .csv file");
        }
        return service.process(me, name, file.getBytes(), reprocess);
    }

    @GetMapping("/runs")
    PageResponse<RunView> runs(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                               @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                               @RequestParam(defaultValue = "0") int page,
                               @RequestParam(defaultValue = "20") int size) {
        return service.runs(DateRange.of(from, to), page, size);
    }

    @GetMapping("/runs/{id}")
    RunView run(@PathVariable Long id) {
        return service.run(id);
    }

    @GetMapping("/records")
    PageResponse<RecordView> records(@RequestParam(required = false) Long runId,
                                     @RequestParam(required = false) Outcome outcome,
                                     @RequestParam(required = false) ReviewStatus review,
                                     @RequestParam(defaultValue = "0") int page,
                                     @RequestParam(defaultValue = "50") int size) {
        return service.records(runId, outcome, review, page, size);
    }

    @PostMapping("/records/{id}/resolve")
    RecordView resolve(@AuthenticationPrincipal AppPrincipal me, @PathVariable Long id,
                       @Valid @RequestBody ResolveRequest body) {
        return service.resolve(me, id, body.note());
    }

    @GetMapping(value = "/template.csv", produces = "text/csv")
    byte[] template() {
        return ReconciliationService.template();
    }
}
