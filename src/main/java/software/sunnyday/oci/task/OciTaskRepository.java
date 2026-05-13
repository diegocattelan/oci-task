package software.sunnyday.oci.task;

import com.intellij.openapi.diagnostic.Logger;
import com.intellij.openapi.progress.ProgressIndicator;
import com.intellij.tasks.LocalTask;
import com.intellij.tasks.Task;
import com.intellij.tasks.TaskRepositoryType;
import com.intellij.tasks.impl.BaseRepository;
import com.intellij.util.xmlb.annotations.OptionTag;
import com.intellij.util.xmlb.annotations.Tag;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Tag("OciTask")
public final class OciTaskRepository extends BaseRepository {
    private static final Logger LOG = Logger.getInstance(OciTaskRepository.class);
    private String module = "";
    private String customView = "";
    private String customViewLabel = "";
    private String listHeaders = "";
    private String idField = "";
    private String summaryField = "";
    private String descriptionField = "";
    private String stateField = "";
    private String closedValues = "";
    private String detailUrlTemplate = "";
    private String timeModule = "";
    private String timeUserId = "";
    private String timeName = "";
    private String timeType = "";

    @SuppressWarnings("unused")
    public OciTaskRepository() {
    }

    public OciTaskRepository(@NotNull TaskRepositoryType<?> type) {
        super(type);
    }

    private OciTaskRepository(@NotNull OciTaskRepository other) {
        super(other);
        module = other.module;
        customView = other.customView;
        customViewLabel = other.customViewLabel;
        listHeaders = other.listHeaders;
        idField = other.idField;
        summaryField = other.summaryField;
        descriptionField = other.descriptionField;
        stateField = other.stateField;
        closedValues = other.closedValues;
        detailUrlTemplate = other.detailUrlTemplate;
        timeModule = other.timeModule;
        timeUserId = other.timeUserId;
        timeName = other.timeName;
        timeType = other.timeType;
    }

    @Override
    public @NotNull OciTaskRepository clone() {
        return new OciTaskRepository(this);
    }

    @Override
    public boolean equals(Object object) {
        if (this == object) {
            return true;
        }
        if (!(object instanceof OciTaskRepository that)) {
            return false;
        }
        return super.equals(object)
                && Objects.equals(module, that.module)
                && Objects.equals(customView, that.customView)
                && Objects.equals(customViewLabel, that.customViewLabel)
                && Objects.equals(listHeaders, that.listHeaders)
                && Objects.equals(idField, that.idField)
                && Objects.equals(summaryField, that.summaryField)
                && Objects.equals(descriptionField, that.descriptionField)
                && Objects.equals(stateField, that.stateField)
                && Objects.equals(closedValues, that.closedValues)
                && Objects.equals(detailUrlTemplate, that.detailUrlTemplate)
                && Objects.equals(timeModule, that.timeModule)
                && Objects.equals(timeUserId, that.timeUserId)
                && Objects.equals(timeName, that.timeName)
                && Objects.equals(timeType, that.timeType);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                getRepositoryType(),
                isShared(),
                getUrl(),
                getCommitMessageFormat(),
                isShouldFormatCommitMessage(),
                getUsername(),
                getPassword(),
                isLoginAnonymously(),
                isUseProxy(),
                isUseHttpAuthentication(),
                module,
                customView,
                customViewLabel,
                listHeaders,
                idField,
                summaryField,
                descriptionField,
                stateField,
                closedValues,
                detailUrlTemplate,
                timeModule,
                timeUserId,
                timeName,
                timeType
        );
    }

    @Override
    public @NotNull String getPresentableName() {
        return "OCI Task";
    }

    @Override
    public boolean isConfigured() {
        return getUrl() != null && !getUrl().isBlank();
    }

    @Override
    protected int getFeatures() {
        return NATIVE_SEARCH | BASIC_HTTP_AUTHORIZATION | TIME_MANAGEMENT;
    }

    @Override
    public @NotNull Task[] getIssues(@Nullable String query, int offset, int limit, boolean withClosed) throws Exception {
        return getIssues(query, offset, limit, withClosed, null);
    }

    @Override
    public @NotNull Task[] getIssues(
            @Nullable String query,
            int offset,
            int limit,
            boolean withClosed,
            @Nullable ProgressIndicator cancelled
    ) throws Exception {
        LOG.info("OCI Task getIssues: query=" + query + ", offset=" + offset + ", limit=" + limit + ", withClosed=" + withClosed);
        List<OciIssue> issues = client().search(query, offset, limit, withClosed);
        LOG.info("OCI Task getIssues result count=" + issues.size());
        return issues.stream()
                .map(issue -> new OciTask(issue, this))
                .toArray(Task[]::new);
    }

    @Override
    public @NotNull Task[] getIssues(@Nullable String query, int max, long since) throws Exception {
        LOG.info("OCI Task getIssues since: query=" + query + ", max=" + max + ", since=" + since);
        List<OciIssue> issues = client().searchUpdatedSince(query, max, since);
        LOG.info("OCI Task getIssues since result count=" + issues.size());
        return issues.stream()
                .map(issue -> new OciTask(issue, this))
                .toArray(Task[]::new);
    }

    @Override
    public @Nullable Task findTask(@NotNull String id) throws Exception {
        LOG.info("OCI Task findTask: id=" + id);
        OciIssue issue = client().find(id);
        LOG.info("OCI Task findTask result=" + (issue == null ? "null" : issue.id()));
        return issue == null ? null : new OciTask(issue, this);
    }

    @Override
    public void updateTimeSpent(@NotNull LocalTask task, @NotNull String timeSpent, @NotNull String comment) throws Exception {
        LOG.info("OCI Task updateTimeSpent: task=" + task.getId() + ", timeSpent=" + timeSpent);
        client().saveTime(task.getId(), timeSpent, comment);
    }

    List<OciCustomView> customViews() throws Exception {
        return client().customViews();
    }

    private OciTaskClient client() {
        return new OciTaskClient(configuredUrl(), getUsername(), getPassword());
    }

    Date updatedDate(long epochMillis) {
        return epochMillis <= 0 ? null : new Date(epochMillis);
    }

    String configuredUrl() {
        String url = getUrl();
        if (url == null || url.isBlank()) {
            return "";
        }

        Map<String, String> params = new LinkedHashMap<>();
        put(params, "module", module);
        put(params, "customView", customView);
        put(params, "listHeaders", listHeaders);
        put(params, "idField", idField);
        put(params, "summaryField", summaryField);
        put(params, "descriptionField", descriptionField);
        put(params, "stateField", stateField);
        put(params, "closedValues", closedValues);
        put(params, "detailUrlTemplate", detailUrlTemplate);
        put(params, "timeModule", timeModule);
        put(params, "timeUserId", timeUserId);
        put(params, "timeName", timeName);
        put(params, "timeType", timeType);
        if (params.isEmpty()) {
            return url;
        }

        String separator = url.contains("#") && !url.endsWith("#") ? "&" : "#";
        StringBuilder builder = new StringBuilder(url);
        for (Map.Entry<String, String> entry : params.entrySet()) {
            builder.append(separator)
                    .append(encode(entry.getKey()))
                    .append("=")
                    .append(encode(entry.getValue()));
            separator = "&";
        }
        return builder.toString();
    }

    private static void put(Map<String, String> params, String key, String value) {
        if (value != null && !value.isBlank()) {
            params.put(key, value.trim());
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }

    @OptionTag("module")
    public String getModule() {
        return module;
    }

    public void setModule(String module) {
        this.module = emptyIfNull(module);
    }

    @OptionTag("customView")
    public String getCustomView() {
        return customView;
    }

    public void setCustomView(String customView) {
        this.customView = emptyIfNull(customView);
    }

    @OptionTag("customViewLabel")
    public String getCustomViewLabel() {
        return customViewLabel;
    }

    public void setCustomViewLabel(String customViewLabel) {
        this.customViewLabel = emptyIfNull(customViewLabel);
    }

    @OptionTag("listHeaders")
    public String getListHeaders() {
        return listHeaders;
    }

    public void setListHeaders(String listHeaders) {
        this.listHeaders = emptyIfNull(listHeaders);
    }

    @OptionTag("idField")
    public String getIdField() {
        return idField;
    }

    public void setIdField(String idField) {
        this.idField = emptyIfNull(idField);
    }

    @OptionTag("summaryField")
    public String getSummaryField() {
        return summaryField;
    }

    public void setSummaryField(String summaryField) {
        this.summaryField = emptyIfNull(summaryField);
    }

    @OptionTag("descriptionField")
    public String getDescriptionField() {
        return descriptionField;
    }

    public void setDescriptionField(String descriptionField) {
        this.descriptionField = emptyIfNull(descriptionField);
    }

    @OptionTag("stateField")
    public String getStateField() {
        return stateField;
    }

    public void setStateField(String stateField) {
        this.stateField = emptyIfNull(stateField);
    }

    @OptionTag("closedValues")
    public String getClosedValues() {
        return closedValues;
    }

    public void setClosedValues(String closedValues) {
        this.closedValues = emptyIfNull(closedValues);
    }

    @OptionTag("detailUrlTemplate")
    public String getDetailUrlTemplate() {
        return detailUrlTemplate;
    }

    public void setDetailUrlTemplate(String detailUrlTemplate) {
        this.detailUrlTemplate = emptyIfNull(detailUrlTemplate);
    }

    @OptionTag("timeModule")
    public String getTimeModule() {
        return timeModule;
    }

    public void setTimeModule(String timeModule) {
        this.timeModule = emptyIfNull(timeModule);
    }

    @OptionTag("timeUserId")
    public String getTimeUserId() {
        return timeUserId;
    }

    public void setTimeUserId(String timeUserId) {
        this.timeUserId = emptyIfNull(timeUserId);
    }

    @OptionTag("timeName")
    public String getTimeName() {
        return timeName;
    }

    public void setTimeName(String timeName) {
        this.timeName = emptyIfNull(timeName);
    }

    @OptionTag("timeType")
    public String getTimeType() {
        return timeType;
    }

    public void setTimeType(String timeType) {
        this.timeType = emptyIfNull(timeType);
    }

    private static String emptyIfNull(String value) {
        return value == null ? "" : value.trim();
    }
}
