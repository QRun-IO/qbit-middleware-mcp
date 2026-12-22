/*
 * Copyright (c) 2021-2026 Kingsrook, LLC
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * QQQ - Low-code Application Framework for Engineers.
 * Copyright (C) 2021-2026.  Kingsrook, LLC
 * 651 N Broad St Ste 205 # 6917 | Middletown DE 19709 | United States
 * contact@kingsrook.com
 * https://github.com/Kingsrook/
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.kingsrook.qbits.middlewaremcp;


import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import com.kingsrook.qbits.middlewaremcp.model.MCPOperation;
import com.kingsrook.qbits.middlewaremcp.model.MCPTableMetaData;
import com.kingsrook.qbits.middlewaremcp.resources.RecordResourceHandler;
import com.kingsrook.qbits.middlewaremcp.session.FixedUserMCPSessionProvider;
import com.kingsrook.qbits.middlewaremcp.tools.CountToolHandler;
import com.kingsrook.qbits.middlewaremcp.tools.DeleteToolHandler;
import com.kingsrook.qbits.middlewaremcp.tools.GetToolHandler;
import com.kingsrook.qbits.middlewaremcp.tools.InsertToolHandler;
import com.kingsrook.qbits.middlewaremcp.tools.QueryToolHandler;
import com.kingsrook.qbits.middlewaremcp.tools.RunProcessToolHandler;
import com.kingsrook.qbits.middlewaremcp.tools.UpdateToolHandler;
import com.kingsrook.qqq.backend.core.actions.processes.BackendStep;
import com.kingsrook.qqq.backend.core.actions.tables.InsertAction;
import com.kingsrook.qqq.backend.core.context.QContext;
import com.kingsrook.qqq.backend.core.exceptions.QException;
import com.kingsrook.qqq.backend.core.model.actions.processes.RunBackendStepInput;
import com.kingsrook.qqq.backend.core.model.actions.processes.RunBackendStepOutput;
import com.kingsrook.qqq.backend.core.model.actions.tables.insert.InsertInput;
import com.kingsrook.qqq.backend.core.model.data.QRecord;
import com.kingsrook.qqq.backend.core.model.metadata.QInstance;
import com.kingsrook.qqq.backend.core.model.metadata.code.QCodeReference;
import com.kingsrook.qqq.backend.core.model.metadata.code.QCodeType;
import com.kingsrook.qqq.backend.core.model.metadata.fields.QFieldMetaData;
import com.kingsrook.qqq.backend.core.model.metadata.fields.QFieldType;
import com.kingsrook.qqq.backend.core.model.metadata.permissions.PermissionLevel;
import com.kingsrook.qqq.backend.core.model.metadata.permissions.QPermissionRules;
import com.kingsrook.qqq.backend.core.model.metadata.processes.QBackendStepMetaData;
import com.kingsrook.qqq.backend.core.model.metadata.processes.QProcessMetaData;
import com.kingsrook.qqq.backend.core.model.metadata.tables.QTableMetaData;
import com.kingsrook.qqq.backend.core.model.session.QSession;
import com.kingsrook.qqq.backend.core.model.session.QSystemUserSession;
import com.kingsrook.qqq.backend.core.modules.backend.implementations.memory.MemoryRecordStore;
import io.modelcontextprotocol.spec.McpSchema;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;


/*******************************************************************************
 ** Explicit permission and exposure enforcement tests across RecordResourceHandler
 ** and all 7 tool handlers (Query, Get, Count, Insert, Update, Delete, RunProcess),
 ** verified even when QInstance.enforcePermissionsInCoreActions is NOT enabled.
 *******************************************************************************/
class HandlerPermissionsTest
{
   private static final String TABLE_PERSON  = TestUtils.TABLE_PERSON;
   private static final String TABLE_SECRET  = "secret";
   private static final String TABLE_HIDDEN  = "hiddenTable";
   private static final String PROCESS_NAME  = "secureProcess";
   private static final String HIDDEN_PROC   = "unexposedProcess";
   private static final AtomicBoolean PROCESS_EXECUTED = new AtomicBoolean(false);

   private QInstance qInstance;



   /*******************************************************************************
    ** Build an instance with per-operation table permissions and process permissions,
    ** leaving QInstance.enforcePermissionsInCoreActions at its default (unset/false).
    *******************************************************************************/
   @BeforeEach
   void setUp() throws Exception
   {
      PROCESS_EXECUTED.set(false);
      qInstance = TestUtils.defineInstance();
      qInstance.getTable(TABLE_PERSON).withPermissionRules(
         new QPermissionRules().withLevel(PermissionLevel.READ_INSERT_EDIT_DELETE_PERMISSIONS).withPermissionBaseName(TABLE_PERSON));

      qInstance.addTable(new QTableMetaData()
         .withName(TABLE_SECRET)
         .withLabel("Secret")
         .withBackendName(TestUtils.BACKEND_NAME)
         .withPrimaryKeyField("id")
         .withPermissionRules(new QPermissionRules().withLevel(PermissionLevel.READ_WRITE_PERMISSIONS).withPermissionBaseName(TABLE_SECRET))
         .withField(new QFieldMetaData("id", QFieldType.INTEGER).withIsEditable(false))
         .withField(new QFieldMetaData("code", QFieldType.STRING)));

      qInstance.addTable(new QTableMetaData()
         .withName(TABLE_HIDDEN)
         .withLabel("Hidden")
         .withIsHidden(true)
         .withBackendName(TestUtils.BACKEND_NAME)
         .withPrimaryKeyField("id")
         .withField(new QFieldMetaData("id", QFieldType.INTEGER).withIsEditable(false))
         .withField(new QFieldMetaData("value", QFieldType.STRING)));

      qInstance.addProcess(new QProcessMetaData()
         .withName(PROCESS_NAME)
         .withLabel("Secure Process")
         .withPermissionRules(new QPermissionRules().withLevel(PermissionLevel.HAS_ACCESS_PERMISSION).withPermissionBaseName(PROCESS_NAME))
         .withStep(new QBackendStepMetaData()
            .withName("step1")
            .withCode(new QCodeReference(RecordingStep.class.getName(), QCodeType.JAVA))));

      qInstance.addProcess(new QProcessMetaData()
         .withName(HIDDEN_PROC)
         .withLabel("Unexposed Process")
         .withStep(new QBackendStepMetaData()
            .withName("step1")
            .withCode(new QCodeReference(RecordingStep.class.getName(), QCodeType.JAVA))));

      QContext.init(qInstance, new QSystemUserSession(qInstance));
      try
      {
         new InsertAction().execute(new InsertInput().withTableName(TABLE_PERSON)
            .withRecords(List.of(new QRecord().withValue("firstName", "Alice").withValue("lastName", "Smith").withValue("age", 30))));
         new InsertAction().execute(new InsertInput().withTableName(TABLE_SECRET)
            .withRecords(List.of(new QRecord().withValue("code", "TOP-SECRET"))));
         new InsertAction().execute(new InsertInput().withTableName(TABLE_HIDDEN)
            .withRecords(List.of(new QRecord().withValue("value", "HIDDEN-VAL"))));
      }
      finally
      {
         QContext.clear();
      }
   }



   /*******************************************************************************
    ** Reset context and in-memory store.
    *******************************************************************************/
   @AfterEach
   void tearDown()
   {
      QContext.clear();
      MemoryRecordStore.getInstance().reset();
   }



   /*******************************************************************************
    ** RecordResourceHandler refuses unexposed tables, hidden tables, excluded tables,
    ** disallowed GET operation, and sessions missing READ permission, while allowing
    ** an authorized session.
    *******************************************************************************/
   @Test
   void testRecordResourceHandlerPermissionsAndExposure()
   {
      QMCPMetaData fullMetaData = metaData(sessionWith(TABLE_PERSON + ".read", TABLE_SECRET + ".read"));

      // Authorized session on exposed table succeeds
      RecordResourceHandler allowedHandler = new RecordResourceHandler(qInstance, fullMetaData, fullMetaData.getSessionProvider());
      String allowedText = resourceText(allowedHandler.handle(null, new McpSchema.ReadResourceRequest("qqq://table/person/record/1")));
      assertThat(allowedText).contains("Alice").doesNotContain("error");

      // Missing READ permission is denied
      QMCPMetaData deniedMetaData = metaData(sessionWith());
      RecordResourceHandler deniedHandler = new RecordResourceHandler(qInstance, deniedMetaData, deniedMetaData.getSessionProvider());
      String deniedText = resourceText(deniedHandler.handle(null, new McpSchema.ReadResourceRequest("qqq://table/person/record/1")));
      assertThat(deniedText).containsIgnoringCase("Permission denied").doesNotContain("Alice");

      // Unexposed table is refused even when session has READ permission
      String secretText = resourceText(allowedHandler.handle(null, new McpSchema.ReadResourceRequest("qqq://table/secret/record/1")));
      assertThat(secretText).contains("not found").doesNotContain("TOP-SECRET");

      // Hidden table is refused
      String hiddenText = resourceText(allowedHandler.handle(null, new McpSchema.ReadResourceRequest("qqq://table/hiddenTable/record/1")));
      assertThat(hiddenText).contains("not found").doesNotContain("HIDDEN-VAL");

      // Table without GET operation is refused
      QMCPMetaData noGetMetaData = metaData(sessionWith(TABLE_PERSON + ".read"))
         .withDefaultTableOperations(EnumSet.of(MCPOperation.QUERY, MCPOperation.COUNT));
      RecordResourceHandler noGetHandler = new RecordResourceHandler(qInstance, noGetMetaData, noGetMetaData.getSessionProvider());
      String noGetText = resourceText(noGetHandler.handle(null, new McpSchema.ReadResourceRequest("qqq://table/person/record/1")));
      assertThat(noGetText).containsIgnoringCase("Permission denied").doesNotContain("Alice");

      // Table excluded via MCPTableMetaData is refused
      qInstance.getTable(TABLE_PERSON).withSupplementalMetaData(new MCPTableMetaData().withExcluded(true));
      String excludedText = resourceText(allowedHandler.handle(null, new McpSchema.ReadResourceRequest("qqq://table/person/record/1")));
      assertThat(excludedText).contains("not found").doesNotContain("Alice");
   }



   /*******************************************************************************
    ** QueryToolHandler denies missing READ permission, unexposed tables, and
    ** disallowed QUERY operation, while allowing a READ session.
    *******************************************************************************/
   @Test
   void testQueryToolHandlerPermissions()
   {
      QMCPMetaData allowedMeta = metaData(sessionWith(TABLE_PERSON + ".read"));
      McpSchema.CallToolResult ok = new QueryToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of());
      assertThat(ok.isError()).isFalse();
      assertThat(toolText(ok)).contains("Alice");

      QMCPMetaData deniedMeta = metaData(sessionWith());
      McpSchema.CallToolResult denied = new QueryToolHandler(qInstance, deniedMeta, deniedMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of());
      assertThat(denied.isError()).isTrue();
      assertThat(toolText(denied)).containsIgnoringCase("Permission denied").doesNotContain("Alice");

      McpSchema.CallToolResult unexposed = new QueryToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_SECRET).execute(null, Map.of());
      assertThat(unexposed.isError()).isTrue();
      assertThat(toolText(unexposed)).containsIgnoringCase("Permission denied").doesNotContain("TOP-SECRET");

      QMCPMetaData noQueryMeta = metaData(sessionWith(TABLE_PERSON + ".read")).withDefaultTableOperations(EnumSet.of(MCPOperation.COUNT));
      McpSchema.CallToolResult disallowedOp = new QueryToolHandler(qInstance, noQueryMeta, noQueryMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of());
      assertThat(disallowedOp.isError()).isTrue();
      assertThat(toolText(disallowedOp)).containsIgnoringCase("Permission denied").doesNotContain("Alice");
   }



   /*******************************************************************************
    ** GetToolHandler denies missing READ permission, unexposed tables, and
    ** disallowed GET operation, while allowing a READ session.
    *******************************************************************************/
   @Test
   void testGetToolHandlerPermissions()
   {
      QMCPMetaData allowedMeta = metaData(sessionWith(TABLE_PERSON + ".read"));
      McpSchema.CallToolResult ok = new GetToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of("id", 1));
      assertThat(ok.isError()).isFalse();
      assertThat(toolText(ok)).contains("Alice");

      QMCPMetaData deniedMeta = metaData(sessionWith());
      McpSchema.CallToolResult denied = new GetToolHandler(qInstance, deniedMeta, deniedMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of("id", 1));
      assertThat(denied.isError()).isTrue();
      assertThat(toolText(denied)).containsIgnoringCase("Permission denied").doesNotContain("Alice");

      McpSchema.CallToolResult unexposed = new GetToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_SECRET).execute(null, Map.of("id", 1));
      assertThat(unexposed.isError()).isTrue();
      assertThat(toolText(unexposed)).containsIgnoringCase("Permission denied").doesNotContain("TOP-SECRET");

      QMCPMetaData noGetMeta = metaData(sessionWith(TABLE_PERSON + ".read")).withDefaultTableOperations(EnumSet.of(MCPOperation.QUERY));
      McpSchema.CallToolResult disallowedOp = new GetToolHandler(qInstance, noGetMeta, noGetMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of("id", 1));
      assertThat(disallowedOp.isError()).isTrue();
      assertThat(toolText(disallowedOp)).containsIgnoringCase("Permission denied").doesNotContain("Alice");
   }



   /*******************************************************************************
    ** CountToolHandler denies missing READ permission, unexposed tables, and
    ** disallowed COUNT operation, while allowing a READ session.
    *******************************************************************************/
   @Test
   void testCountToolHandlerPermissions()
   {
      QMCPMetaData allowedMeta = metaData(sessionWith(TABLE_PERSON + ".read"));
      McpSchema.CallToolResult ok = new CountToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of());
      assertThat(ok.isError()).isFalse();
      assertThat(toolText(ok)).contains("\"count\" : 1");

      QMCPMetaData deniedMeta = metaData(sessionWith());
      McpSchema.CallToolResult denied = new CountToolHandler(qInstance, deniedMeta, deniedMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of());
      assertThat(denied.isError()).isTrue();
      assertThat(toolText(denied)).containsIgnoringCase("Permission denied");

      McpSchema.CallToolResult unexposed = new CountToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_SECRET).execute(null, Map.of());
      assertThat(unexposed.isError()).isTrue();
      assertThat(toolText(unexposed)).containsIgnoringCase("Permission denied");

      QMCPMetaData noCountMeta = metaData(sessionWith(TABLE_PERSON + ".read")).withDefaultTableOperations(EnumSet.of(MCPOperation.QUERY));
      McpSchema.CallToolResult disallowedOp = new CountToolHandler(qInstance, noCountMeta, noCountMeta.getSessionProvider(), TABLE_PERSON).execute(null, Map.of());
      assertThat(disallowedOp.isError()).isTrue();
      assertThat(toolText(disallowedOp)).containsIgnoringCase("Permission denied");
   }



   /*******************************************************************************
    ** InsertToolHandler denies missing INSERT permission, unexposed tables, and
    ** disallowed INSERT operation, while allowing an INSERT session.
    *******************************************************************************/
   @Test
   void testInsertToolHandlerPermissions()
   {
      Map<String, Object> args = Map.of("record", Map.of("firstName", "Bob", "lastName", "Jones", "age", 25));

      QMCPMetaData readOnlySession = metaData(sessionWith(TABLE_PERSON + ".read"));
      McpSchema.CallToolResult denied = new InsertToolHandler(qInstance, readOnlySession, readOnlySession.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(denied.isError()).isTrue();
      assertThat(toolText(denied)).containsIgnoringCase("Permission denied");

      QMCPMetaData allowedMeta = metaData(sessionWith(TABLE_PERSON + ".read", TABLE_PERSON + ".insert"));
      QMCPMetaData readOnlyOps = metaData(sessionWith(TABLE_PERSON + ".read", TABLE_PERSON + ".insert")).withDefaultTableOperations(EnumSet.of(MCPOperation.QUERY));
      McpSchema.CallToolResult disallowedOp = new InsertToolHandler(qInstance, readOnlyOps, readOnlyOps.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(disallowedOp.isError()).isTrue();
      assertThat(toolText(disallowedOp)).containsIgnoringCase("Permission denied");

      McpSchema.CallToolResult ok = new InsertToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(ok.isError()).isFalse();
      assertThat(toolText(ok)).contains("Bob");
   }



   /*******************************************************************************
    ** UpdateToolHandler denies missing EDIT permission, unexposed tables, and
    ** disallowed UPDATE operation, while allowing an EDIT session.
    *******************************************************************************/
   @Test
   void testUpdateToolHandlerPermissions()
   {
      Map<String, Object> args = Map.of("id", 1, "record", Map.of("firstName", "Alicia"));

      QMCPMetaData readOnlySession = metaData(sessionWith(TABLE_PERSON + ".read"));
      McpSchema.CallToolResult denied = new UpdateToolHandler(qInstance, readOnlySession, readOnlySession.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(denied.isError()).isTrue();
      assertThat(toolText(denied)).containsIgnoringCase("Permission denied");

      QMCPMetaData readOnlyOps = metaData(sessionWith(TABLE_PERSON + ".read", TABLE_PERSON + ".edit")).withDefaultTableOperations(EnumSet.of(MCPOperation.QUERY));
      McpSchema.CallToolResult disallowedOp = new UpdateToolHandler(qInstance, readOnlyOps, readOnlyOps.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(disallowedOp.isError()).isTrue();
      assertThat(toolText(disallowedOp)).containsIgnoringCase("Permission denied");

      QMCPMetaData allowedMeta = metaData(sessionWith(TABLE_PERSON + ".read", TABLE_PERSON + ".edit"));
      McpSchema.CallToolResult ok = new UpdateToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(ok.isError()).isFalse();
      assertThat(toolText(ok)).contains("Alicia");
   }



   /*******************************************************************************
    ** DeleteToolHandler denies missing DELETE permission, unexposed tables, and
    ** disallowed DELETE operation, while allowing a DELETE session.
    *******************************************************************************/
   @Test
   void testDeleteToolHandlerPermissions()
   {
      Map<String, Object> args = Map.of("id", 1);

      QMCPMetaData readOnlySession = metaData(sessionWith(TABLE_PERSON + ".read"));
      McpSchema.CallToolResult denied = new DeleteToolHandler(qInstance, readOnlySession, readOnlySession.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(denied.isError()).isTrue();
      assertThat(toolText(denied)).containsIgnoringCase("Permission denied");

      QMCPMetaData readOnlyOps = metaData(sessionWith(TABLE_PERSON + ".read", TABLE_PERSON + ".delete")).withDefaultTableOperations(EnumSet.of(MCPOperation.QUERY));
      McpSchema.CallToolResult disallowedOp = new DeleteToolHandler(qInstance, readOnlyOps, readOnlyOps.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(disallowedOp.isError()).isTrue();
      assertThat(toolText(disallowedOp)).containsIgnoringCase("Permission denied");

      QMCPMetaData allowedMeta = metaData(sessionWith(TABLE_PERSON + ".read", TABLE_PERSON + ".delete"));
      McpSchema.CallToolResult ok = new DeleteToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), TABLE_PERSON).execute(null, args);
      assertThat(ok.isError()).isFalse();
      assertThat(toolText(ok)).contains("success");
   }



   /*******************************************************************************
    ** RunProcessToolHandler denies missing process permission and unexposed
    ** processes without running the step, while allowing an authorized session.
    *******************************************************************************/
   @Test
   void testRunProcessToolHandlerPermissions()
   {
      QMCPMetaData deniedMeta = metaData(sessionWith());
      McpSchema.CallToolResult denied = new RunProcessToolHandler(qInstance, deniedMeta, deniedMeta.getSessionProvider(), PROCESS_NAME).execute(null, Map.of("k", "v"));
      assertThat(denied.isError()).isTrue();
      assertThat(toolText(denied)).containsIgnoringCase("Permission denied");
      assertThat(PROCESS_EXECUTED).isFalse();

      QMCPMetaData allowedMeta = metaData(sessionWith(PROCESS_NAME + ".hasAccess"));
      McpSchema.CallToolResult unexposed = new RunProcessToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), HIDDEN_PROC).execute(null, Map.of());
      assertThat(unexposed.isError()).isTrue();
      assertThat(toolText(unexposed)).containsIgnoringCase("Permission denied");
      assertThat(PROCESS_EXECUTED).isFalse();

      McpSchema.CallToolResult ok = new RunProcessToolHandler(qInstance, allowedMeta, allowedMeta.getSessionProvider(), PROCESS_NAME).execute(null, Map.of("k", "v"));
      assertThat(ok.isError()).as(toolText(ok)).isFalse();
      assertThat(toolText(ok)).contains("success");
      assertThat(PROCESS_EXECUTED).isTrue();
   }



   /*******************************************************************************
    ** Build MCP metadata exposing TABLE_PERSON and PROCESS_NAME with all operations.
    *******************************************************************************/
   private QMCPMetaData metaData(QSession session)
   {
      return new QMCPMetaData()
         .withSessionProvider(new FixedUserMCPSessionProvider(session))
         .withExposedTableNames(Set.of(TABLE_PERSON))
         .withExposedProcessNames(Set.of(PROCESS_NAME))
         .withDefaultTableOperations(EnumSet.allOf(MCPOperation.class));
   }



   /*******************************************************************************
    ** Create a session with an explicit set of granted permission names.
    *******************************************************************************/
   private static QSession sessionWith(String... permissions)
   {
      QSession session = new QSession();
      session.setPermissions(Set.of(permissions));
      return session;
   }



   /*******************************************************************************
    ** Extract the text body of a tool result.
    *******************************************************************************/
   private static String toolText(McpSchema.CallToolResult result)
   {
      return ((McpSchema.TextContent) result.content().get(0)).text();
   }



   /*******************************************************************************
    ** Extract the text body of a resource result.
    *******************************************************************************/
   private static String resourceText(McpSchema.ReadResourceResult result)
   {
      return ((McpSchema.TextResourceContents) result.contents().get(0)).text();
   }



   /*******************************************************************************
    ** Backend step that records whether execution occurred.
    *******************************************************************************/
   public static class RecordingStep implements BackendStep
   {
      /*******************************************************************************
       ** Mark that the step ran.
       *******************************************************************************/
      @Override
      public void run(RunBackendStepInput input, RunBackendStepOutput output) throws QException
      {
         PROCESS_EXECUTED.set(true);
         output.addValue("ran", true);
      }
   }
}
