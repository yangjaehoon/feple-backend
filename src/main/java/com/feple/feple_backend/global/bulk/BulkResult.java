package com.feple.feple_backend.global.bulk;

import java.util.List;

/**
 * 여러 줄을 한 번에 입력받은 결과. 일부 줄이 실패해도 나머지는 저장하므로, 어떤 줄이 왜 빠졌는지
 * 줄마다 알려준다. 같은 내용을 다시 제출하면 이미 저장된 줄은 SKIPPED가 된다.
 */
public record BulkResult(List<Row> rows) {

    public enum Status {
        ADDED("추가"),
        // 등록되지 않은 아티스트의 줄을 후보 아티스트의 출연 기록으로 저장했다
        CANDIDATE("후보 저장"),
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

        public static Row candidate(String input, String detail) {
            return new Row(input, Status.CANDIDATE, detail);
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

    /** 무엇이든 저장된 줄 수 — 정식 아티스트로 추가한 줄과 후보로 저장한 줄 */
    public long savedCount() {
        return count(Status.ADDED) + count(Status.CANDIDATE);
    }

    public boolean hasFailures() {
        return count(Status.FAILED) > 0;
    }

    /** 실패한 줄의 원래 입력 — 입력칸에 다시 채워 고쳐 넣게 한다. */
    public List<String> failedLines() {
        return rows.stream().filter(row -> row.status() == Status.FAILED).map(Row::input).toList();
    }

    // 후보 저장은 그 기능을 쓸 때만 보여준다
    public String getSummary() {
        long candidates = count(Status.CANDIDATE);
        return "추가 " + count(Status.ADDED) + "건, " + (candidates > 0 ? "후보 저장 " + candidates + "건, " : "")
                + "건너뜀 " + count(Status.SKIPPED) + "건, 실패 " + count(Status.FAILED) + "건";
    }
}
