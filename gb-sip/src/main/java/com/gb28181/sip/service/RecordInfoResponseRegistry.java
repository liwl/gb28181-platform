package com.gb28181.sip.service;

import com.gb28181.domain.model.GbRecordItem;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 设备录像查询 (RecordInfo) 多分包响应聚合器（按 SN 匹配 SumNum 自动完成）
 */
@Component
public class RecordInfoResponseRegistry {

    private static class PendingQuery {
        final CompletableFuture<List<GbRecordItem>> future = new CompletableFuture<>();
        final CopyOnWriteArrayList<GbRecordItem> items = new CopyOnWriteArrayList<>();
    }

    private final ConcurrentHashMap<String, PendingQuery> pendingMap = new ConcurrentHashMap<>();

    public CompletableFuture<List<GbRecordItem>> register(String sn) {
        PendingQuery pq = new PendingQuery();
        pendingMap.put(sn, pq);
        return pq.future;
    }

    public void append(String sn, int sumNum, List<GbRecordItem> batch) {
        PendingQuery pq = pendingMap.get(sn);
        if (pq == null) {
            return;
        }
        if (batch != null && !batch.isEmpty()) {
            pq.items.addAll(batch);
        }
        if (sumNum <= 0 || pq.items.size() >= sumNum) {
            PendingQuery removed = pendingMap.remove(sn);
            if (removed != null) {
                List<GbRecordItem> sorted = new ArrayList<>(removed.items);
                sorted.sort(Comparator.comparing(
                        item -> item.getStartTime() != null ? item.getStartTime() : ""));
                removed.future.complete(sorted);
            }
        }
    }

    /**
     * 超时兜底：返回已收到的录像片段并清理注册表
     */
    public List<GbRecordItem> finishOnTimeout(String sn) {
        PendingQuery removed = pendingMap.remove(sn);
        if (removed == null) {
            return List.of();
        }
        List<GbRecordItem> sorted = new ArrayList<>(removed.items);
        sorted.sort(Comparator.comparing(item -> item.getStartTime() != null ? item.getStartTime() : ""));
        removed.future.complete(sorted);
        return sorted;
    }
}
