/*
 * Copyright (c) 2021-2024 Kingsrook, LLC
 * SPDX-License-Identifier: Apache-2.0
 */

/*
 * QQQ - Low-code Application Framework for Engineers.
 * Copyright (C) 2021-2024.  Kingsrook, LLC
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

package com.kingsrook.qbits.middlewaremcp.tools;


import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.kingsrook.qbits.middlewaremcp.QMCPMetaData;
import com.kingsrook.qbits.middlewaremcp.TableAccess;
import com.kingsrook.qbits.middlewaremcp.model.MCPOperation;
import com.kingsrook.qbits.middlewaremcp.session.MCPSessionProviderInterface;
import com.kingsrook.qqq.backend.core.actions.permissions.PermissionEnforcement;
import com.kingsrook.qqq.backend.core.actions.permissions.PermissionsHelper;
import com.kingsrook.qqq.backend.core.actions.permissions.TablePermissionSubType;
import com.kingsrook.qqq.backend.core.actions.tables.InsertAction;
import com.kingsrook.qqq.backend.core.exceptions.QException;
import com.kingsrook.qqq.backend.core.model.actions.tables.insert.InsertInput;
import com.kingsrook.qqq.backend.core.model.actions.tables.insert.InsertOutput;
import com.kingsrook.qqq.backend.core.model.data.QRecord;
import com.kingsrook.qqq.backend.core.model.metadata.QInstance;


/*******************************************************************************
 ** Tool handler for "insert_{tableName}" — inserts a new record.
 ** This is an opt-in operation (only registered when INSERT is in allowedOperations).
 *******************************************************************************/
public class InsertToolHandler extends AbstractQQQToolHandler
{
   private final String tableName;



   /*******************************************************************************
    **
    *******************************************************************************/
   public InsertToolHandler(QInstance qInstance, QMCPMetaData mcpMetaData, MCPSessionProviderInterface sessionProvider, String tableName)
   {
      super(qInstance, mcpMetaData, sessionProvider);
      this.tableName = tableName;
   }



   /*******************************************************************************
    **
    *******************************************************************************/
   @Override
   @SuppressWarnings("unchecked")
   protected Object doExecute(Map<String, Object> arguments) throws QException
   {
      TableAccess.checkTableOperationThrowing(qInstance, mcpMetaData, tableName, MCPOperation.INSERT);

      Object recordArg = arguments.get("record");
      if(!(recordArg instanceof Map))
      {
         return Map.of("error", "record is required and must be an object mapping field names to values");
      }

      Map<String, Object> recordMap = (Map<String, Object>) recordArg;
      QRecord             record    = mapToRecord(recordMap);

      InsertInput insertInput = new InsertInput();
      insertInput.setTableName(tableName);
      insertInput.setRecords(List.of(record));
      insertInput.setPermissionEnforcement(PermissionEnforcement.ENFORCE);

      PermissionsHelper.checkTablePermissionThrowing(insertInput, TablePermissionSubType.INSERT);

      InsertOutput insertOutput = new InsertAction().execute(insertInput);

      Map<String, Object> result = new LinkedHashMap<>();
      if(insertOutput.getRecords() != null && !insertOutput.getRecords().isEmpty())
      {
         QRecord inserted = insertOutput.getRecords().get(0);
         if(inserted.getErrors() != null && !inserted.getErrors().isEmpty())
         {
            result.put("error", "Insert failed: " + inserted.getErrors().get(0).getMessage());
         }
         else
         {
            result.put("success", true);
            result.put("record", recordToMap(inserted));
         }
      }
      else
      {
         result.put("error", "Insert failed: no record returned");
      }

      return result;
   }



   /*******************************************************************************
    ** Convert a field→value map to a QRecord.
    *******************************************************************************/
   private QRecord mapToRecord(Map<String, Object> recordMap)
   {
      QRecord record = new QRecord();
      record.setTableName(tableName);
      for(Map.Entry<String, Object> entry : recordMap.entrySet())
      {
         Object value = entry.getValue();
         if(value instanceof Serializable || value == null)
         {
            record.setValue(entry.getKey(), (Serializable) value);
         }
         else
         {
            record.setValue(entry.getKey(), String.valueOf(value));
         }
      }
      return record;
   }

}
