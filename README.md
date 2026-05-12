# OCI Task Connector

IntelliJ IDEA plugin that exposes a custom task/issue system through the IDE's native
Tasks and Contexts integration.

## GraphQL contract

The connector uses the same `recordList` GraphQL query used by the Vue component in:

```text
/Users/diegocattelan/IdeaProjects/vue-components/modules/VueComponents/components/commons/schemas/recordList.query.ts
```

Configure the repository URL as the GraphQL endpoint. Optional connector settings can
be passed in the URL fragment, so they are not sent to the server as HTTP query params.

```text
https://crm.opencrmitalia.com/public/graphql/index.php#module=HelpDesk&idField=ticket_no&summaryField=ticket_title&stateField=ticketstatus
```

Supported fragment options:

```text
module=HelpDesk
customView=12
listHeaders=ticket_no,ticket_title,ticketstatus,modifiedtime
idField=ticket_no
summaryField=ticket_title
descriptionField=description
stateField=ticketstatus
updatedAtField=modifiedtime
orderBy=modifiedtime
sortOrder=DESC
closedValues=Closed,Resolved,Done
detailUrlTemplate=https://example.com/detail/{recordId}
tokenUrl=https://crm.opencrmitalia.com/public/graphql/token.php
timeModule=GreenTimeControl
timeUserId=95
timeName=Sviluppo
timeType=Non rendicontare
```

Defaults target the `Issues` module:

```text
module=Issues
idField=lbl_issue_number
summaryField=issues_title
descriptionField=cf_acf_rtf_2123
stateField=cf_2125
closedValues=Done,Canceled
```

The connector maps each `recordList.records[]` item to an IntelliJ task. It uses the
configured field names from `fields[].apiName`, falling back to the `summaryField`
flag and `entityName` when a configured summary is not available.

When username/password are configured in IntelliJ, the connector authenticates with
the same GraphQL mutation used by `AuthenticatePage.vue`:

```graphql
mutation login($username: String!, $password: String!) {
  login(username: $username, password: $password) {
    access_token
    refresh_token
  }
}
```

It then sends `X-Authorization: Bearer <access_token>` with the `recordList` query.
When username/password are empty, it falls back to requesting a token from
`/public/graphql/token.php` on the same host. Use `tokenUrl=false` in the URL fragment
to disable that fallback behavior.

## Time tracking

The repository supports IntelliJ time tracking. When the IDE sends tracked time, the
connector creates a `GreenTimeControl` record through the `recordSave` mutation. The
tracked IntelliJ task id, for example `I6249`, is first resolved back to the CRM
numeric record id and sent in the `issue` field. The assigned user is resolved from
the authenticated `currentUser` GraphQL query after login.

Time tracking defaults can be overridden in the repository URL fragment:

```text
timeModule=GreenTimeControl
timeUserId=95
timeName=Sviluppo
timeType=Non rendicontare
```

Use `timeUserId` only to force a specific assigned user id; when omitted, the current
CRM user id is used.

## Run in a sandbox IDE

```bash
./gradlew runIde
```

To keep the task server configuration stable across `runIde` executions, create a
local `.oci-task.properties` file in the project opened by the sandbox IDE, in this
plugin project directory, or point to it with `-Doci.task.config=/absolute/path` /
`OCI_TASK_CONFIG=/absolute/path`.

```properties
url=https://crm.opencrmitalia.com/public/graphql/index.php#module=Issues
username=d.cattelan
password=your-local-password
```

The local `.oci-task.properties` file is ignored by Git.

If you do not have a Gradle wrapper yet, import the project in IntelliJ IDEA and let it
use the bundled Gradle integration, or run `gradle wrapper` from a machine with Gradle
installed.
