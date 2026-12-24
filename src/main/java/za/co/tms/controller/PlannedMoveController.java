package za.co.tms.controller;

import io.swagger.v3.oas.annotations.Operation;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import za.co.tms.dto.PlannedMoveDTO;
import za.co.tms.dto.PlannedMoveRequest;
import za.co.tms.dto.TenancyRecordDTO;
import za.co.tms.service.PlannedMoveService;
import za.co.tms.service.TenancyHistoryService;
import za.co.tms.service.TenantService;

import java.util.List;

@RestController
@RequestMapping("/planned-moves")
public class PlannedMoveController {

    private final PlannedMoveService plannedMoveService;
    private final TenancyHistoryService tenancyHistoryService;
    private final TenantService tenantService;

    public PlannedMoveController(PlannedMoveService plannedMoveService, TenancyHistoryService tenancyHistoryService,
                                 TenantService tenantService) {
        this.plannedMoveService = plannedMoveService;
        this.tenancyHistoryService = tenancyHistoryService;
        this.tenantService = tenantService;
    }

    @GetMapping("/pending")
    @Operation(summary = "List all pending planned moves")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<List<PlannedMoveDTO>> getPending() {
        return ResponseEntity.ok(plannedMoveService.findPending().stream().map(PlannedMoveDTO::new).toList());
    }

    @GetMapping("/tenant/{tenantId}")
    @Operation(summary = "List a tenant's planned moves (all statuses)")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<List<PlannedMoveDTO>> getForTenant(@PathVariable Integer tenantId) {
        return ResponseEntity.ok(plannedMoveService.findByTenant(tenantId).stream().map(PlannedMoveDTO::new).toList());
    }

    @GetMapping("/tenant/{tenantId}/history")
    @Operation(summary = "A tenant's tenancy history: rooms, dates and rent")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<List<TenancyRecordDTO>> getHistory(@PathVariable Integer tenantId) {
        return ResponseEntity.ok(tenancyHistoryService.getHistory(tenantService.findTenantById(tenantId)));
    }

    @PostMapping("/create")
    @Operation(summary = "Plan a move-out or room move for a date")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<PlannedMoveDTO> create(@RequestBody PlannedMoveRequest request) {
        return ResponseEntity.ok(new PlannedMoveDTO(plannedMoveService.schedule(request)));
    }

    @PutMapping("/update/{id}")
    @Operation(summary = "Change the date, target room or note of a pending move")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<PlannedMoveDTO> update(@PathVariable Long id, @RequestBody PlannedMoveRequest request) {
        return ResponseEntity.ok(new PlannedMoveDTO(plannedMoveService.update(id, request)));
    }

    @PutMapping("/{id}/cancel")
    @Operation(summary = "Cancel a pending move")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<PlannedMoveDTO> cancel(@PathVariable Long id) {
        return ResponseEntity.ok(new PlannedMoveDTO(plannedMoveService.cancel(id)));
    }
}