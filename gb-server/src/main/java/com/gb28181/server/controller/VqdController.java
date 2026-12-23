package com.gb28181.server.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.gb28181.common.model.ApiResult;
import com.gb28181.domain.entity.GbVqdTaskLog;
import com.gb28181.domain.mapper.GbVqdTaskLogMapper;
import com.gb28181.server.security.RequirePermission;
import com.gb28181.server.service.LicenseService;
import com.gb28181.server.service.VqdDiagnosisService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 视频质量诊断 (VQD) 巡检与报表导出接口
 */
@RestController
@RequestMapping("/api/v1/vqd")
@RequiredArgsConstructor
public class VqdController {

    private final VqdDiagnosisService vqdDiagnosisService;
    private final GbVqdTaskLogMapper vqdLogMapper;
    private final LicenseService licenseService;

    @RequirePermission("device:manage")
    @PostMapping("/run")
    public ApiResult<Map<String, Object>> runDiagnosis(@RequestParam(required = false) String deviceId,
                                                       @RequestParam(defaultValue = "true") boolean snapOnlineStreams) {
        licenseService.assertModuleEnabled("VQD");
        return ApiResult.ok(vqdDiagnosisService.runDiagnosis(deviceId, snapOnlineStreams));
    }

    @GetMapping("/logs")
    public ApiResult<Page<GbVqdTaskLog>> pageLogs(@RequestParam(defaultValue = "1") long pageNum,
                                                  @RequestParam(defaultValue = "20") long pageSize,
                                                  @RequestParam(required = false) String diagnosisStatus) {
        LambdaQueryWrapper<GbVqdTaskLog> wrapper = new LambdaQueryWrapper<>();
        if (diagnosisStatus != null && !diagnosisStatus.isBlank()) {
            wrapper.eq(GbVqdTaskLog::getDiagnosisStatus, diagnosisStatus);
        }
        wrapper.orderByDesc(GbVqdTaskLog::getCheckedTime);
        return ApiResult.ok(vqdLogMapper.selectPage(new Page<>(pageNum, pageSize), wrapper));
    }

    @RequirePermission("video:download")
    @GetMapping("/export-csv")
    public ResponseEntity<byte[]> exportCsv() {
        String csv = vqdDiagnosisService.buildCsvReport();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"vqd_diagnosis_report.csv\"")
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .body(csv.getBytes(StandardCharsets.UTF_8));
    }
}
