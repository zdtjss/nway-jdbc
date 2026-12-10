package com.nway.spring.jdbc.sql.fill.incrementer;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

class IdWorkerTest {

    @Test
    void sequenceRejectsInvalidWorkerAndDatacenterId() {

        Assertions.assertThrows(IllegalArgumentException.class, () -> new Sequence(-1, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new Sequence(32, 0));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new Sequence(0, -1));
        Assertions.assertThrows(IllegalArgumentException.class, () -> new Sequence(0, 32));
    }

    @Test
    void sequenceGeneratesUniquePositiveIds() {

        Sequence sequence = new Sequence(0, 0);
        Set<Long> ids = ConcurrentHashMap.newKeySet();

        for (int i = 0; i < 10_000; i++) {
            long id = sequence.nextId();
            Assertions.assertTrue(id > 0, "ID 必须为正数");
            Assertions.assertTrue(ids.add(id), "同一实例生成的 ID 不能重复");
        }
    }

    @Test
    void sequenceGeneratesUniqueIdsConcurrently() throws Exception {

        final int threads = 8;
        final int idsPerThread = 2_000;
        Sequence sequence = new Sequence(1, 1);
        ExecutorService executor = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>(threads);
        Set<Long> ids = ConcurrentHashMap.newKeySet();

        try {
            for (int i = 0; i < threads; i++) {
                futures.add(executor.submit(() -> {
                    start.await();
                    for (int j = 0; j < idsPerThread; j++) {
                        ids.add(sequence.nextId());
                    }
                    return null;
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(30, TimeUnit.SECONDS);
            }
        } finally {
            executor.shutdownNow();
        }

        Assertions.assertEquals(threads * idsPerThread, ids.size(), "并发生成的 ID 不能重复");
    }

    @Test
    void sequenceRejectsLargeClockDrift() {

        long base = System.currentTimeMillis();
        FakeClockSequence sequence = new FakeClockSequence(base);

        sequence.nextId();
        sequence.setNow(base - 1_000);

        Assertions.assertThrows(IllegalStateException.class, sequence::nextId);
        Assertions.assertEquals(1L, sequence.getClockDriftCount());
    }

    @Test
    void idWorkerProvidesExpectedHelperValues() {

        Assertions.assertTrue(IdWorker.getId() > 0);
        Assertions.assertTrue(Long.parseLong(IdWorker.getIdStr()) > 0);
        Assertions.assertTrue(IdWorker.getMillisecond().matches("\\d{17}"));
        Assertions.assertTrue(IdWorker.getTimeId().matches("\\d{17,}"));

        Set<String> uuids = ConcurrentHashMap.newKeySet();
        for (int i = 0; i < 100; i++) {
            String uuid = IdWorker.get32UUID();
            Assertions.assertEquals(32, uuid.length());
            Assertions.assertFalse(uuid.contains("-"));
            Assertions.assertTrue(uuids.add(uuid), "UUID 不能重复");
        }
    }

    private static class FakeClockSequence extends Sequence {

        private long now;

        private FakeClockSequence(long now) {
            super(0, 0);
            this.now = now;
        }

        private void setNow(long now) {
            this.now = now;
        }

        @Override
        protected long timeGen() {
            return now;
        }
    }
}
