package com.example.calcite.schema;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.calcite.sql.type.SqlTypeName;
import org.apache.calcite.util.ImmutableBitSet;
import org.checkerframework.checker.nullness.qual.Nullable;

import com.example.calcite.distribution.Distribution;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Helper class for Parsing Calcite schemas from JSON. */
public class JsonSchema {
  /** Default database schema. */
  private static final String DEFAULT_SCHEMA_JSON = """
      {
        "tables": [
          {
            "name": "users",
            "rowCount": 10000,
            "keys": [["id"]],
            "columns": [
              {"name": "id", "type": "integer", "nullable": false},
              {"name": "name", "type": "varchar", "nullable": false},
              {"name": "dep_id", "type": "integer"}
            ]
          },
          {
            "name": "departments",
            "rowCount": 1000,
            "keys": [["id"]],
            "columns": [
              {"name": "id", "type": "integer", "nullable": false},
              {"name": "name", "type": "varchar", "nullable": false}
            ]
          }
        ]
      }
      """;

  private JsonSchema() {}

  /** Creates default schema. */
  public static Schema createDefault() throws JsonProcessingException {
    return parse(DEFAULT_SCHEMA_JSON);
  }

  /** Parses JSON string and creates schema from it */
  public static Schema parse(String schemaJson) throws JsonProcessingException {
    JsonNode root = new ObjectMapper().readTree(schemaJson);
    if (!root.isObject()) {
      throw new IllegalArgumentException("Schema is not an object");
    }

    Map<String, SchemaTable> tables = new HashMap<>();
    for (JsonNode tableNode : getFieldArray(root, "tables", "schema")) {
      if (!tableNode.isObject()) {
        throw new IllegalArgumentException("Table is not an object");
      }

      String tableName = getFieldText(tableNode, "name", "table");

      // reading optional number of rows
      Double rowCount = null;
      JsonNode rowCountNode = tableNode.get("rowCount");
      if (rowCountNode != null) {
        if (!rowCountNode.isNumber() || rowCountNode.doubleValue() < 0) {
          throw new IllegalArgumentException("Field 'rowCount' in table '" + tableName
              + "' is not a non-negative number");
        }
        rowCount = rowCountNode.doubleValue();
      }

      List<SchemaTable.Column> columns = new ArrayList<>();
      for (JsonNode columnNode : getFieldArray(tableNode, "columns", "table '" + tableName + "'")) {
        if (!columnNode.isObject()) {
          throw new IllegalArgumentException("Column of table '" + tableName
              + "' is not an object");
        }

        // reading column name, type and nullable flag
        String columnName =
            getFieldText(columnNode, "name", "column of table '" + tableName + "'");
        String typeName =
            getFieldText(columnNode, "type", "column '" + tableName + "." + columnName + "'");

        boolean isNullable = true;
        JsonNode nullableNode = columnNode.get("nullable");
        if (nullableNode != null) {
          if (!nullableNode.isBoolean()) {
            throw new IllegalArgumentException("Field 'nullable' in column '" + tableName + "."
                + columnName + "' is not a boolean");
          }
          isNullable = nullableNode.booleanValue();
        }

        // parsing type name
        SqlTypeName type = SqlTypeName.get(typeName.toUpperCase(Locale.ROOT));
        if (type == null) {
          throw new IllegalArgumentException("Unknown type '" + typeName + "' for column '"
              + tableName + "." + columnName + "'");
        }

        // reading precision (or length) and scale
        String columnDescription = "column '" + tableName + "." + columnName + "'";
        Integer precision =
            getFieldNonNegativeInteger(columnNode, "precision", columnDescription);
        Integer length = getFieldNonNegativeInteger(columnNode, "length", columnDescription);
        Integer scale = getFieldNonNegativeInteger(columnNode, "scale", columnDescription);

        // checkint that only precision or length is specified
        if (precision != null && length != null) {
          throw new IllegalArgumentException("Both 'precision' and 'length' are specified for "
              + columnDescription);
        }
        if (length != null) {
          precision = length;
        }

        // checking that Calcite type supports precision without scale
        if (precision != null && !type.allowsPrecNoScale()) {
          throw new IllegalArgumentException("Type " + type + " of " + columnDescription
              + " does not support precision");
        }

        if (scale != null) {
          // checking that Calcite type supports scale
          if (!type.allowsPrecScale(true, true)) {
            throw new IllegalArgumentException("Type " + type + " of " + columnDescription
                + " does not support scale");
          }

          // checking that precision/length is specified
          if (precision == null) {
            throw new IllegalArgumentException("Scale is specified without precision for "
                + columnDescription);
          }
        }

        // adding column to list of columns
        columns.add(new SchemaTable.Column(columnName, type, isNullable, precision, scale));
      }

      List<ImmutableBitSet> keys = parseKeys(tableNode, tableName, columns);
      Distribution distribution = parseDistribution(tableNode, tableName, columns);
      tables.put(tableName, new SchemaTable(columns, rowCount, keys, distribution));
    }

    return new Schema(tables);
  }

  /**
   * Parses optional list of unique keys for table, each key is list of column names.
   * Returns empty list if keys are not present in JSON.
   */
  private static List<ImmutableBitSet> parseKeys(JsonNode tableNode, String tableName,
      List<SchemaTable.Column> columns) {
    // checking if keys child node exists
    JsonNode keysNode = tableNode.get("keys");
    if (keysNode == null) {
      return List.of();
    }

    // parsing all keys from keys child node
    String tableDescription = "table '" + tableName + "'";
    List<ImmutableBitSet> keys = new ArrayList<>();
    for (JsonNode keyNode : getFieldArray(tableNode, "keys", tableDescription)) {
      // checking that keys element is an array
      if (!keyNode.isArray() || keyNode.isEmpty()) {
        throw new IllegalArgumentException("Key of " + tableDescription
            + " is not a non-empty array");
      }

      // reading list of field names for element
      ImmutableBitSet.Builder key = ImmutableBitSet.builder();
      for (JsonNode columnNode : keyNode) {
        // checking that key element is string
        if (!columnNode.isTextual()) {
          throw new IllegalArgumentException("Key column of " + tableDescription
              + " is not a string");
        }

        // reading column name and finding column index by name
        String columnName = columnNode.textValue();
        int index = -1;
        for (int i = 0; i < columns.size(); i++) {
          if (columns.get(i).name.equals(columnName)) {
            index = i;
            break;
          }
        }

        // checking that column with specified name exists
        if (index < 0) {
          throw new IllegalArgumentException("Unknown key column '" + columnName + "' in "
              + tableDescription);
        }

        // checking for duplicate key column
        if (key.get(index)) {
          throw new IllegalArgumentException("Duplicate key column '" + columnName + "' in "
              + tableDescription);
        }

        // checking that key column is not nullable
        if (columns.get(index).isNullable) {
          throw new IllegalArgumentException("Key column '" + columnName + "' of "
              + tableDescription + " is nullable");
        }

        key.set(index);
      }
      keys.add(key.build());
    }

    return keys;
  }

  /**
   * Parses optional distribution for table. Returns SINGLETON distribution if distribution
   * is not specified.
   */
  private static Distribution parseDistribution(JsonNode tableNode, String tableName,
      List<SchemaTable.Column> columns) {
    String tableDescription = "table '" + tableName + "'";
    String name = tableNode.get("distribution") == null
        ? "SINGLETON"
        : getFieldText(tableNode, "distribution", tableDescription);

    // checking that distribution keys are specified only for hash sharded distribution
    boolean isHashSharded = name.toUpperCase(Locale.ROOT).equals("HASH_SHARDED");
    if (tableNode.get("distributionKeys") == null) {
      if (isHashSharded) {
        throw new IllegalArgumentException("Distribution keys are not specified for "
            + tableDescription);
      }
    } else if (!isHashSharded) {
      throw new IllegalArgumentException("Distribution keys are specified for not hash "
          + "sharded " + tableDescription);
    }

    switch (name.toUpperCase(Locale.ROOT)) {
    case "REPLICATED":
      return Distribution.REPLICATED;
    case "RANDOM":
      return Distribution.RANDOM;
    case "HASH_SHARDED":
      return Distribution.hash(parseDistributionKeys(tableNode, tableDescription, columns));
    case "SINGLETON":
      return Distribution.SINGLETON;
    default:
      throw new IllegalArgumentException("Unknown distribution '" + name + "' for "
          + tableDescription);
    }
  }

  /** Parses list of distribution key column names into list of column indexes. */
  private static List<Integer> parseDistributionKeys(JsonNode tableNode,
      String tableDescription, List<SchemaTable.Column> columns) {
    JsonNode keysNode = getFieldArray(tableNode, "distributionKeys", tableDescription);
    if (keysNode.isEmpty()) {
      throw new IllegalArgumentException("Distribution keys of " + tableDescription
          + " are empty");
    }

    List<Integer> keys = new ArrayList<>();
    for (JsonNode columnNode : keysNode) {
      // checking that key element is string
      if (!columnNode.isTextual()) {
        throw new IllegalArgumentException("Distribution key column of " + tableDescription
            + " is not a string");
      }

      // reading column name and finding column index by name
      String columnName = columnNode.textValue();
      int index = -1;
      for (int i = 0; i < columns.size(); i++) {
        if (columns.get(i).name.equals(columnName)) {
          index = i;
          break;
        }
      }

      // checking that column with specified name exists
      if (index < 0) {
        throw new IllegalArgumentException("Unknown distribution key column '" + columnName
            + "' in " + tableDescription);
      }

      // checking for duplicate key column
      if (keys.contains(index)) {
        throw new IllegalArgumentException("Duplicate distribution key column '" + columnName
            + "' in " + tableDescription);
      }

      keys.add(index);
    }

    return keys;
  }

  /**
   * Returns text value for specified field, throws exception if field is not found
   * or is not a string.
   */
  private static String getFieldText(JsonNode node, String field, String owner) {
    JsonNode value = node.get(field);
    if (value == null) {
      throw new IllegalArgumentException("Can't find field '" + field + "' in " + owner);
    }

    if (!value.isTextual()) {
      throw new IllegalArgumentException("Field '" + field + "' in " + owner
          + " is not a string");
    }

    return value.textValue();
  }

  /**
   * Returns integer value for specified optional field, or null if field is not found.
   * Throws exception if field is not a non-negative integer.
   */
  private static @Nullable Integer getFieldNonNegativeInteger(JsonNode node, String field,
      String description) {
    JsonNode value = node.get(field);
    if (value == null) {
      return null;
    }

    if (!value.isInt() || value.intValue() < 0) {
      throw new IllegalArgumentException("Field '" + field + "' in " + description
          + " is not a non-negative integer");
    }

    return value.intValue();
  }

  /**
   * Returns array value for specified field, throws exception if field is not found
   * or is not an array.
   */
  private static JsonNode getFieldArray(JsonNode node, String field, String owner) {
    JsonNode value = node.get(field);
    if (value == null) {
      throw new IllegalArgumentException("Can't find field '" + field + "' in " + owner);
    }

    if (!value.isArray()) {
      throw new IllegalArgumentException("Field '" + field + "' in " + owner
          + " is not an array");
    }

    return value;
  }
}
