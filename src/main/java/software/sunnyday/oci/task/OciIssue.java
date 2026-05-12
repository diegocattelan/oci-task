package software.sunnyday.oci.task;

import org.jetbrains.annotations.Nullable;

record OciIssue(
        String id,
        String recordId,
        String summary,
        @Nullable String description,
        @Nullable String state,
        boolean closed,
        @Nullable String url,
        long updatedAt
) {
    String summaryOrId() {
        return summary == null || summary.isBlank() ? id : summary;
    }
}
