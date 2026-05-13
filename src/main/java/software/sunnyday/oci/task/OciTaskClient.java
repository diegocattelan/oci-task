package software.sunnyday.oci.task;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.intellij.openapi.diagnostic.Logger;

import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class OciTaskClient {
    private static final Logger LOG = Logger.getInstance(OciTaskClient.class);
    private static final Gson GSON = new Gson();
    private static final String RECORD_LIST_QUERY = """
            query recordList($module: String!, $customView: Int, $listHeaders: [String], $page: Int, $orderBy: String, $sortOrder: String, $searchParams: String, $tag: Int, $relationId: Int, $relationValue: Int) {
              recordList(module: $module, customView: $customView, listHeaders: $listHeaders, page: $page, orderBy: $orderBy, sortOrder: $sortOrder, searchParams: $searchParams, tag: $tag, relationId: $relationId, relationValue: $relationValue) {
                records {
                  id
                  entityName
                  fields {
                    apiName
                    formattedValue
                    headerField
                    summaryField
                    rawValue
                    label
                    name
                  }
                }
                totalCount
                totalPages
              }
            }
            """;
    private static final String MODULE_DETAIL_QUERY = """
            query moduleDetail($module: String!, $relationId: Int, $relationValue: Int) {
              moduleDetail(module: $module, relationId: $relationId, relationValue: $relationValue) {
                customViews {
                  mine {
                    id
                    label
                    isDeletable
                    isEditable
                  }
                  shared {
                    id
                    label
                    isDeletable
                    isEditable
                  }
                }
              }
            }
            """;
    private static final String LOGIN_MUTATION = """
            mutation login($username: String!, $password: String!) {
              login(username: $username, password: $password) {
                access_token
                refresh_token
              }
            }
            """;
    private static final String REFRESH_TOKEN_MUTATION = """
            mutation refreshToken($refreshToken: String!, $accessToken: String!) {
              refreshToken(refresh_token: $refreshToken, access_token: $accessToken) {
                access_token
                refresh_token
              }
            }
            """;
    private static final String CURRENT_USER_QUERY = """
            query currentUser {
              currentUser {
                id
                username
                email
                firstName
                lastName
                isAdmin
                language
                image
                roleId
                roleName
              }
            }
            """;
    private static final String RECORD_SAVE_MUTATION = """
            mutation recordSave($module: String!, $fields: [_Field], $inventory: _Inventory, $sourceModule: String, $sourceRecord: Int) {
              recordSave(module: $module, fields: $fields, inventory: $inventory, sourceModule: $sourceModule, sourceRecord: $sourceRecord) {
                id
                is_new
                module
                workflowQueue {
                  blockId
                  blockLabel
                  execId
                  nextStepTime
                  recordId
                  workflowId
                  workflowName
                }
              }
            }
            """;
    private static final DateTimeFormatter CRM_DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();
    private final String endpointUrl;
    private final String tokenUrl;
    private final Config config;
    private final String username;
    private final String password;
    private String bearerToken;
    private String refreshToken;
    private String currentUserId;

    OciTaskClient(String repositoryUrl, String username, String password) {
        this.endpointUrl = normalizeEndpoint(stripFragment(repositoryUrl));
        this.tokenUrl = tokenUrl(endpointUrl, Config.from(repositoryUrl));
        this.config = Config.from(repositoryUrl);
        this.username = username;
        this.password = password;
        LOG.info("OCI Task client configured: endpoint=" + endpointUrl
                + ", module=" + config.module()
                + ", authMode=" + (username == null || username.isBlank() ? "token-endpoint" : "login-mutation"));
    }

    List<OciIssue> search(String query, int offset, int limit, boolean withClosed) throws IOException, InterruptedException {
        int page = offset <= 0 ? 1 : (offset / Math.max(limit, 1)) + 1;
        JsonObject variables = baseVariables(query, page);
        JsonElement body = send(variables);
        List<OciIssue> issues = parseIssues(body);
        if (withClosed) {
            return issues;
        }
        return issues.stream().filter(issue -> !issue.closed()).toList();
    }

    List<OciIssue> searchUpdatedSince(String query, int max, long since) throws IOException, InterruptedException {
        JsonObject variables = baseVariables(query, 1);
        JsonElement body = send(variables);
        return parseIssues(body).stream()
                .filter(issue -> since <= 0 || issue.updatedAt() <= 0 || issue.updatedAt() >= since)
                .limit(Math.max(max, 1))
                .toList();
    }

    OciIssue find(String id) throws IOException, InterruptedException {
        JsonObject variables = baseVariables(id, 1);
        JsonElement body = send(variables);
        return parseIssues(body).stream()
                .filter(issue -> id.equals(issue.id()))
                .findFirst()
                .orElse(null);
    }

    List<OciCustomView> customViews() throws IOException, InterruptedException {
        JsonObject variables = new JsonObject();
        variables.addProperty("module", config.module());

        JsonObject payload = new JsonObject();
        payload.addProperty("query", MODULE_DETAIL_QUERY);
        payload.add("variables", variables);

        JsonObject json = postGraphQL(payload, "moduleDetail");
        JsonObject data = json.getAsJsonObject("data");
        JsonObject moduleDetail = data == null ? null : data.getAsJsonObject("moduleDetail");
        JsonObject customViews = moduleDetail == null ? null : moduleDetail.getAsJsonObject("customViews");
        List<OciCustomView> result = new ArrayList<>();
        appendCustomViews(result, customViews == null ? null : customViews.get("mine"));
        appendCustomViews(result, customViews == null ? null : customViews.get("shared"));
        return result;
    }

    void saveTime(String taskId, String timeSpent, String comment) throws IOException, InterruptedException {
        OciIssue issue = find(taskId);
        if (issue == null || issue.recordId() == null || issue.recordId().isBlank()) {
            throw new IOException("Cannot send time tracking information: CRM record id not found for task " + taskId);
        }

        long durationMillis = parseDurationMillis(timeSpent);
        if (durationMillis <= 0) {
            throw new IOException("Cannot send time tracking information: unsupported duration '" + timeSpent + "'");
        }

        Instant end = Instant.now();
        Instant start = end.minusMillis(durationMillis);
        double hours = Math.round((durationMillis / 3_600_000.0) * 100.0) / 100.0;
        String assignedUserId = firstNonBlank(config.timeTrackingUserId(), currentUserId());
        if (assignedUserId == null) {
            throw new IOException("Cannot send time tracking information: current user id not found");
        }

        JsonArray fields = new JsonArray();
        addField(fields, "name", "Oggetto", rawString(config.timeTrackingName()));
        addField(fields, "assigned_user_id", "Assegnato a", rawString(assignedUserId));
        addField(fields, "date_start", "Data e Ora inizio", rawString(CRM_DATE_TIME.format(start)));
        addField(fields, "due_date", "Data e Ora di fine", rawString(CRM_DATE_TIME.format(end)));
        addField(fields, "isLineItemActive", "Attiva righe prodotto", "false");
        addField(fields, "cf_1410", "Tipo", rawString(config.timeTrackingType()));
        addField(fields, "cf_1920", "Ore da scalare", "0");
        addField(fields, "payment", "Pagamento", "null");
        addField(fields, "cf_2535", "test colori", "null");
        addField(fields, "stato_pagamento_consulente_est", "Stato pagamento consulente esterno", rawString("Da pagare"));
        addField(fields, "fatturato_fornitore", "Fatturato fornitore", "false");
        addField(fields, "ordine_fornitore", "Ordine fornitore", rawString("0"));
        addField(fields, "valore", "Valore", "0");
        addField(fields, "todo", "Todo", rawString("0"));
        addField(fields, "issue", "Issue", rawString(issue.recordId()));
        addField(fields, "helpdeskid", "Ticket", rawString("0"));
        addField(fields, "accountsid", "Organizzazioni", rawString("0"));
        addField(fields, "projectid", "Progetti", rawString("0"));
        addField(fields, "servicecontractsid", "Contratti di servizio", rawString("0"));
        addField(fields, "projecttaskid", "Compiti di Progetto", rawString("0"));
        addField(fields, "comunicazioni", "Comunicazioni", rawString("0"));
        addField(fields, "description", "Descrizione", rawString(comment == null || comment.isBlank() ? "Time tracking IntelliJ" : comment));
        addField(fields, "working_hours", "Ore di lavoro", decimal(hours));
        addField(fields, "non_working_hours", "Ore non di lavoro", "0");

        JsonObject variables = new JsonObject();
        variables.addProperty("module", config.timeTrackingModule());
        variables.add("fields", fields);
        postRecordSave(variables);
    }

    private JsonObject baseVariables(String query, int page) {
        JsonObject variables = new JsonObject();
        variables.addProperty("module", config.module());
        variables.addProperty("page", page);
        variables.addProperty("orderBy", config.orderBy());
        variables.addProperty("sortOrder", config.sortOrder());
        if (query != null && !query.isBlank()) {
            variables.addProperty("searchParams", query);
        }
        if (config.customView() != null) {
            variables.addProperty("customView", config.customView());
        }
        if (!config.listHeaders().isEmpty()) {
            JsonArray headers = new JsonArray();
            config.listHeaders().forEach(headers::add);
            variables.add("listHeaders", headers);
        }
        return variables;
    }

    private JsonElement send(JsonObject variables) throws IOException, InterruptedException {
        LOG.info("OCI Task recordList request: endpoint=" + endpointUrl + ", variables=" + variables);
        JsonObject payload = new JsonObject();
        payload.addProperty("query", RECORD_LIST_QUERY);
        payload.add("variables", variables);

        JsonObject json = postGraphQL(payload, "recordList");
        JsonArray records = records(json.get("data"));
        LOG.info("OCI Task recordList parsed records=" + records.size());
        return json.getAsJsonObject("data");
    }

    private void postRecordSave(JsonObject variables) throws IOException, InterruptedException {
        LOG.info("OCI Task recordSave request: endpoint=" + endpointUrl + ", module=" + variables.get("module"));
        JsonObject payload = new JsonObject();
        payload.addProperty("query", RECORD_SAVE_MUTATION);
        payload.add("variables", variables);

        postGraphQL(payload, "recordSave");
    }

    private JsonObject postGraphQL(JsonObject payload, String operation) throws IOException, InterruptedException {
        return postGraphQL(payload, operation, true);
    }

    private JsonObject postGraphQL(JsonObject payload, String operation, boolean retryOnAuthFailure) throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(endpointUrl))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(payload), StandardCharsets.UTF_8));
        String token = fetchBearerToken();
        if (token != null && !token.isBlank()) {
            request.header("X-Authorization", "Bearer " + token);
            LOG.info("OCI Task " + operation + " auth header attached: X-Authorization Bearer tokenLength=" + token.length());
        } else {
            LOG.info("OCI Task " + operation + " auth header not attached");
        }

        HttpResponse<String> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        LOG.info("OCI Task " + operation + " response: status=" + response.statusCode());
        if (isAuthHttpFailure(response.statusCode()) && retryOnAuthFailure && renewBearerToken()) {
            LOG.info("OCI Task " + operation + " retrying after token renewal");
            return postGraphQL(payload, operation, false);
        }
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            LOG.warn("OCI Task " + operation + " HTTP error body: " + abbreviate(response.body()));
            throw new IOException("GraphQL " + operation + " returned HTTP " + response.statusCode() + ": " + response.body());
        }

        JsonObject json = parseJsonObject(response.body(), "GraphQL " + operation);
        JsonElement errors = json.get("errors");
        if (errors != null && errors.isJsonArray() && !errors.getAsJsonArray().isEmpty()) {
            LOG.warn("OCI Task " + operation + " GraphQL errors: " + errors);
            if (isAuthGraphQLError(errors) && retryOnAuthFailure && renewBearerToken()) {
                LOG.info("OCI Task " + operation + " retrying after token renewal");
                return postGraphQL(payload, operation, false);
            }
            if ("recordList".equals(operation)) {
                throw new IOException(recordListError(errors));
            }
            throw new IOException("GraphQL " + operation + " errors: " + errors);
        }
        return json;
    }

    private String fetchBearerToken() throws IOException, InterruptedException {
        if (bearerToken != null && !bearerToken.isBlank()) {
            return bearerToken;
        }
        if (username != null && !username.isBlank()) {
            LOG.info("OCI Task authenticating with login mutation");
            bearerToken = login();
            return bearerToken;
        }
        if (tokenUrl == null || tokenUrl.isBlank()) {
            LOG.info("OCI Task token endpoint disabled");
            return null;
        }
        LOG.info("OCI Task fetching token from " + tokenUrl);
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(tokenUrl))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.noBody());
        if (username != null && !username.isBlank()) {
            String token = username + ":" + (password == null ? "" : password);
            request.header("Authorization", "Basic " + Base64.getEncoder().encodeToString(token.getBytes(StandardCharsets.UTF_8)));
        }

        HttpResponse<String> response = httpClient.send(request.build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        LOG.info("OCI Task token endpoint response: status=" + response.statusCode());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            LOG.warn("OCI Task token endpoint HTTP error body: " + abbreviate(response.body()));
            throw new IOException("GraphQL token endpoint returned HTTP " + response.statusCode() + ": " + response.body());
        }

        JsonElement parsed = GSON.fromJson(response.body(), JsonElement.class);
        if (parsed == null || parsed.isJsonNull()) {
            return null;
        }
        if (parsed.isJsonPrimitive()) {
            return parsed.getAsString();
        }
        if (!parsed.isJsonObject()) {
            throw new IOException("GraphQL token endpoint returned an unsupported JSON value: " + abbreviate(response.body()));
        }

        JsonObject object = parsed.getAsJsonObject();
        String token = firstNonBlank(
                objectString(object, "token"),
                objectString(object, "accessToken"),
                objectString(object, "access_token"),
                objectString(object, "jwt"),
                objectString(object, "value")
        );
        if (token == null) {
            LOG.warn("OCI Task token endpoint response without token field: " + abbreviate(response.body()));
            throw new IOException("GraphQL token endpoint response does not contain a token field: " + abbreviate(response.body()));
        }
        LOG.info("OCI Task token endpoint returned a bearer token");
        bearerToken = token;
        return bearerToken;
    }

    private String login() throws IOException, InterruptedException {
        JsonObject variables = new JsonObject();
        variables.addProperty("username", username);
        variables.addProperty("password", password == null ? "" : password);

        JsonObject payload = new JsonObject();
        payload.addProperty("query", LOGIN_MUTATION);
        payload.add("variables", variables);

        HttpRequest request = HttpRequest.newBuilder(URI.create(endpointUrl))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(payload), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        LOG.info("OCI Task login response: status=" + response.statusCode());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            LOG.warn("OCI Task login HTTP error body: " + abbreviate(response.body()));
            throw new IOException("GraphQL login returned HTTP " + response.statusCode() + ": " + response.body());
        }

        JsonObject json = parseJsonObject(response.body(), "GraphQL login");
        JsonElement errors = json.get("errors");
        if (errors != null && errors.isJsonArray() && !errors.getAsJsonArray().isEmpty()) {
            LOG.warn("OCI Task login GraphQL errors: " + errors);
            throw new IOException("GraphQL login errors: " + errors);
        }

        JsonObject data = json.getAsJsonObject("data");
        JsonObject login = data == null ? null : data.getAsJsonObject("login");
        String accessToken = login == null ? null : objectString(login, "access_token");
        String newRefreshToken = login == null ? null : objectString(login, "refresh_token");
        if (accessToken == null || accessToken.isBlank()) {
            LOG.warn("OCI Task login response without access_token: " + abbreviate(response.body()));
            throw new IOException("GraphQL login response does not contain access_token: " + abbreviate(response.body()));
        }
        refreshToken = newRefreshToken;
        LOG.info("OCI Task login succeeded");
        return accessToken;
    }

    private boolean renewBearerToken() throws IOException, InterruptedException {
        if (refreshToken != null && !refreshToken.isBlank() && bearerToken != null && !bearerToken.isBlank()) {
            String refreshed = refreshBearerToken();
            if (refreshed != null && !refreshed.isBlank()) {
                bearerToken = refreshed;
                currentUserId = null;
                return true;
            }
        }

        if (username != null && !username.isBlank()) {
            LOG.info("OCI Task token refresh unavailable or failed; falling back to login mutation");
            bearerToken = login();
            currentUserId = null;
            return bearerToken != null && !bearerToken.isBlank();
        }

        bearerToken = null;
        currentUserId = null;
        return false;
    }

    private String refreshBearerToken() throws IOException, InterruptedException {
        JsonObject variables = new JsonObject();
        variables.addProperty("refreshToken", refreshToken);
        variables.addProperty("accessToken", bearerToken);

        JsonObject payload = new JsonObject();
        payload.addProperty("query", REFRESH_TOKEN_MUTATION);
        payload.add("variables", variables);

        HttpRequest request = HttpRequest.newBuilder(URI.create(endpointUrl))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(GSON.toJson(payload), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        LOG.info("OCI Task refreshToken response: status=" + response.statusCode());
        if (response.statusCode() < 200 || response.statusCode() >= 300) {
            LOG.warn("OCI Task refreshToken HTTP error body: " + abbreviate(response.body()));
            return null;
        }

        JsonObject json = parseJsonObject(response.body(), "GraphQL refreshToken");
        JsonElement errors = json.get("errors");
        if (errors != null && errors.isJsonArray() && !errors.getAsJsonArray().isEmpty()) {
            LOG.warn("OCI Task refreshToken GraphQL errors: " + errors);
            return null;
        }

        JsonObject data = json.getAsJsonObject("data");
        JsonObject refresh = data == null ? null : data.getAsJsonObject("refreshToken");
        String accessToken = refresh == null ? null : objectString(refresh, "access_token");
        String newRefreshToken = refresh == null ? null : objectString(refresh, "refresh_token");
        if (accessToken == null || accessToken.isBlank()) {
            LOG.warn("OCI Task refreshToken response without access_token: " + abbreviate(response.body()));
            return null;
        }
        refreshToken = firstNonBlank(newRefreshToken, refreshToken);
        LOG.info("OCI Task refreshToken succeeded");
        return accessToken;
    }

    private String currentUserId() throws IOException, InterruptedException {
        if (currentUserId != null && !currentUserId.isBlank()) {
            return currentUserId;
        }

        String token = fetchBearerToken();
        if (token == null || token.isBlank()) {
            return null;
        }

        JsonObject payload = new JsonObject();
        payload.addProperty("query", CURRENT_USER_QUERY);

        JsonObject json = postGraphQL(payload, "currentUser");

        JsonObject data = json.getAsJsonObject("data");
        JsonObject currentUser = data == null ? null : data.getAsJsonObject("currentUser");
        currentUserId = currentUser == null ? null : objectString(currentUser, "id");
        if (currentUserId == null || currentUserId.isBlank()) {
            LOG.warn("OCI Task currentUser response without id: " + abbreviate(json.toString()));
            throw new IOException("GraphQL currentUser response does not contain id: " + abbreviate(json.toString()));
        }
        LOG.info("OCI Task currentUser resolved id=" + currentUserId);
        return currentUserId;
    }

    private List<OciIssue> parseIssues(JsonElement data) {
        JsonArray records = records(data);
        List<OciIssue> result = new ArrayList<>();
        for (JsonElement element : records) {
            JsonObject record = element.getAsJsonObject();
            Map<String, String> fields = fields(record);
            String recordId = recordString(record, "id");
            String id = firstNonBlank(fields.get(config.idField()), recordId);
            String summary = firstNonBlank(
                    fields.get(config.summaryField()),
                    summaryField(record),
                    recordString(record, "entityName"),
                    id
            );
            String state = firstNonBlank(
                    fields.get(config.stateField()),
                    fields.get("state"),
                    fields.get("status"),
                    fields.get("ticketstatus")
            );
            String description = firstNonBlank(fields.get(config.descriptionField()), fields.get("description"));
            long updatedAt = parseEpochMillis(firstNonBlank(fields.get(config.updatedAtField()), fields.get("modifiedtime"), fields.get("updated_at")));
            boolean closed = config.closedValues().contains(normalize(state));
            String url = config.detailUrlTemplate().isBlank()
                    ? null
                    : config.detailUrlTemplate().replace("{id}", id).replace("{recordId}", recordId == null ? id : recordId);
            result.add(new OciIssue(id, recordId, summary, description, state, closed, url, updatedAt));
        }
        return result;
    }

    private static JsonArray records(JsonElement data) {
        if (data == null || !data.isJsonObject()) {
            return new JsonArray();
        }
        JsonObject recordList = data.getAsJsonObject().getAsJsonObject("recordList");
        if (recordList == null) {
            return new JsonArray();
        }
        JsonElement records = recordList.get("records");
        return records != null && records.isJsonArray() ? records.getAsJsonArray() : new JsonArray();
    }

    private static void appendCustomViews(List<OciCustomView> result, JsonElement views) {
        if (views == null || !views.isJsonArray()) {
            return;
        }
        for (JsonElement element : views.getAsJsonArray()) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject view = element.getAsJsonObject();
            String id = objectString(view, "id");
            String label = objectString(view, "label");
            if (id != null && !id.isBlank()) {
                result.add(new OciCustomView(id, label));
            }
        }
    }

    private static Map<String, String> fields(JsonObject record) {
        Map<String, String> fields = new HashMap<>();
        JsonElement fieldElement = record.get("fields");
        if (fieldElement == null || !fieldElement.isJsonArray()) {
            return fields;
        }
        for (JsonElement element : fieldElement.getAsJsonArray()) {
            JsonObject field = element.getAsJsonObject();
            String value = firstNonBlank(recordString(field, "formattedValue"), recordString(field, "rawValue"));
            if (value != null) {
                putField(fields, recordString(field, "apiName"), value);
                putField(fields, recordString(field, "name"), value);
                putField(fields, recordString(field, "label"), value);
            }
        }
        return fields;
    }

    private static void putField(Map<String, String> fields, String key, String value) {
        if (key != null && !key.isBlank()) {
            fields.put(key, value);
        }
    }

    private static String summaryField(JsonObject record) {
        JsonElement fieldElement = record.get("fields");
        if (fieldElement == null || !fieldElement.isJsonArray()) {
            return null;
        }
        for (JsonElement element : fieldElement.getAsJsonArray()) {
            JsonObject field = element.getAsJsonObject();
            JsonElement summaryField = field.get("summaryField");
            if (summaryField != null && !summaryField.isJsonNull() && summaryField.getAsBoolean()) {
                return firstNonBlank(recordString(field, "formattedValue"), recordString(field, "rawValue"));
            }
        }
        return null;
    }

    private static String recordString(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        return value.getAsString();
    }

    private static long parseEpochMillis(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }
        try {
            long parsed = Long.parseLong(value);
            return parsed < 10_000_000_000L ? parsed * 1000 : parsed;
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static String stripFragment(String value) {
        if (value == null) {
            return "";
        }
        int fragmentIndex = value.indexOf('#');
        return fragmentIndex < 0 ? value : value.substring(0, fragmentIndex);
    }

    private static String normalizeEndpoint(String value) {
        URI uri = URI.create(value);
        String path = uri.getPath();
        if (path == null || path.isBlank() || "/".equals(path)) {
            return value.replaceAll("/+$", "") + "/public/graphql/index.php";
        }
        return value;
    }

    private static String tokenUrl(String endpointUrl, Config config) {
        if ("false".equalsIgnoreCase(config.tokenUrl())) {
            return null;
        }
        if (config.tokenUrl() != null && !config.tokenUrl().isBlank()) {
            return config.tokenUrl();
        }
        URI uri = URI.create(endpointUrl);
        String origin = uri.getScheme() + "://" + uri.getAuthority();
        return origin + "/public/graphql/token.php";
    }

    private static Map<String, String> fragmentParams(String value) {
        Map<String, String> params = new HashMap<>();
        if (value == null) {
            return params;
        }
        int fragmentIndex = value.indexOf('#');
        if (fragmentIndex < 0 || fragmentIndex == value.length() - 1) {
            return params;
        }
        for (String part : value.substring(fragmentIndex + 1).split("&")) {
            int separator = part.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            params.put(
                    decode(part.substring(0, separator)),
                    decode(part.substring(separator + 1))
            );
        }
        return params;
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static String objectString(JsonObject object, String key) {
        JsonElement value = object.get(key);
        if (value == null || value.isJsonNull()) {
            return null;
        }
        return value.getAsString();
    }

    private static void addField(JsonArray fields, String name, String label, String rawValue) {
        JsonObject field = new JsonObject();
        field.addProperty("name", name);
        field.addProperty("label", label);
        field.addProperty("rawValue", rawValue);
        fields.add(field);
    }

    private static String rawString(String value) {
        return GSON.toJson(value == null ? "" : value);
    }

    private static String decimal(double value) {
        if (value == Math.rint(value)) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    private static long parseDurationMillis(String value) {
        if (value == null || value.isBlank()) {
            return 0;
        }

        long total = 0;
        java.util.regex.Matcher matcher = java.util.regex.Pattern
                .compile("(\\d+)\\s*([hHmM])")
                .matcher(value);
        while (matcher.find()) {
            long amount = Long.parseLong(matcher.group(1));
            String unit = matcher.group(2).toLowerCase(Locale.ROOT);
            total += "h".equals(unit) ? Duration.ofHours(amount).toMillis() : Duration.ofMinutes(amount).toMillis();
        }
        if (total > 0) {
            return total;
        }

        try {
            return Duration.ofMinutes(Long.parseLong(value.trim())).toMillis();
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static JsonObject parseJsonObject(String body, String source) throws IOException {
        JsonElement parsed = GSON.fromJson(body, JsonElement.class);
        if (parsed == null || !parsed.isJsonObject()) {
            throw new IOException(source + " did not return a JSON object: " + abbreviate(body));
        }
        return parsed.getAsJsonObject();
    }

    private String recordListError(JsonElement errors) {
        String text = errors.toString();
        if (text.contains("Accesso negato") || text.contains("denied.gif")) {
            return "GraphQL recordList access denied for module '" + config.module()
                    + "'. Check the module name or the user's CRM permissions.";
        }
        return "GraphQL recordList errors for module '" + config.module() + "': " + errors;
    }

    private static String abbreviate(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 500 ? value : value.substring(0, 500) + "...";
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isAuthHttpFailure(int statusCode) {
        return statusCode == 401 || statusCode == 403;
    }

    private static boolean isAuthGraphQLError(JsonElement errors) {
        String text = normalize(errors.toString());
        return text.contains("token")
                || text.contains("jwt")
                || text.contains("auth")
                || text.contains("unauthorized")
                || text.contains("forbidden")
                || text.contains("expired")
                || text.contains("scad")
                || text.contains("accesso negato");
    }

    private record Config(
            String module,
            Integer customView,
            List<String> listHeaders,
            String idField,
            String summaryField,
            String descriptionField,
            String stateField,
            String updatedAtField,
            String orderBy,
            String sortOrder,
            Set<String> closedValues,
            String detailUrlTemplate,
            String tokenUrl,
            String timeTrackingModule,
            String timeTrackingUserId,
            String timeTrackingName,
            String timeTrackingType
    ) {
        static Config from(String repositoryUrl) {
            Map<String, String> params = fragmentParams(repositoryUrl);
            String module = params.getOrDefault("module", "Issues");
            boolean issuesModule = "Issues".equalsIgnoreCase(module);
            return new Config(
                    module,
                    intOrNull(params.get("customView")),
                    csv(params.get("listHeaders")),
                    params.getOrDefault("idField", issuesModule ? "lbl_issue_number" : "ticket_no"),
                    params.getOrDefault("summaryField", issuesModule ? "issues_title" : "ticket_title"),
                    params.getOrDefault("descriptionField", issuesModule ? "cf_acf_rtf_2123" : "description"),
                    params.getOrDefault("stateField", issuesModule ? "cf_2125" : "ticketstatus"),
                    params.getOrDefault("updatedAtField", "modifiedtime"),
                    params.getOrDefault("orderBy", "modifiedtime"),
                    params.getOrDefault("sortOrder", "DESC"),
                    normalizedSet(params.getOrDefault("closedValues", issuesModule ? "done,canceled" : "closed,resolved,done,completato,chiuso")),
                    params.getOrDefault("detailUrlTemplate", ""),
                    params.getOrDefault("tokenUrl", ""),
                    params.getOrDefault("timeModule", "GreenTimeControl"),
                    firstNonBlank(params.get("timeUserId"), params.get("assignedUserId")),
                    params.getOrDefault("timeName", "Sviluppo"),
                    params.getOrDefault("timeType", "Non rendicontare")
            );
        }

        private static Integer intOrNull(String value) {
            if (value == null || value.isBlank()) {
                return null;
            }
            return Integer.parseInt(value);
        }

        private static List<String> csv(String value) {
            if (value == null || value.isBlank()) {
                return List.of();
            }
            return Arrays.stream(value.split(","))
                    .map(String::trim)
                    .filter(item -> !item.isBlank())
                    .toList();
        }

        private static Set<String> normalizedSet(String value) {
            Set<String> result = new HashSet<>();
            csv(value).stream().map(OciTaskClient::normalize).forEach(result::add);
            return result;
        }
    }
}
