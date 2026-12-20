package com.feple.feple_backend.global.bulk;

import java.util.List;

/**
 * 여러 줄을 한 번에 입력받은 결과. 일부 줄이 실패해도 나머지는 저장하므로, 어떤 줄이 왜 빠졌는지
 * 줄마다 알려준다. 같은 내용을 다시 제출하면 이미 저장된 줄은 SKIPPED가 된다.
 */
public record BulkResult(List<Row> rows) {

    public enum Status {
        ADDED("추가"),
        SKIPPED("건너뜀"),
        FAILED("실패");

        private final String label;

        Status(String label) {
            this.label = label;
        }

        public String getLabel() {
            return label;
        }
    }

    public record Row(String input, Status status, String detail) {

        public static Row added(String input, String detail) {
            return new Row(input, Status.ADDED, detail);
        }

        public static Row skipped(String input, String detail) {
            return new Row(input, Status.SKIPPED, detail);
        }

        public static Row failed(String input, String detail) {
            return new Row(input, Status.FAILED, detail);
        }
    }

    public BulkResult {
        rows = List.copyOf(rows);
    }

    public long count(Status status) {
        return rows.stream().filter(row -> row.status() == status).count();
    }

    public String getSummary() {
        return "추가 " + count(Status.ADDED) + "건, 건너뜀 " + count(Status.SKIPPED)
                + "건, 실패 " + count(Status.FAILED) + "건";
    }
}
