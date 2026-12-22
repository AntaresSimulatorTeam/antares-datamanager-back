/**
 * Copyright (c) 2025, RTE (http://www.rte-france.com)
 * This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/.
 */
package com.rte_france.antares.datamanager_back.util.timeseries_manager;

import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import org.apache.poi.openxml4j.exceptions.OpenXML4JException;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.model.StylesTable;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.springframework.http.HttpStatus;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.xml.parsers.ParserConfigurationException;

import static com.rte_france.antares.datamanager_back.util.DecimalUtils.parseDouble;

/**
 * Utility class for reading time series data from text or Excel and producing a matrix
 */
public final class TimeSeriesReader {
  private static final String ERROR_FILE_IS_EMPTY = "File is empty";
  private static final String ERROR_FILE_NOT_FOUND = "File not found: {0}";
  private static final String ERROR_EXCEL_FILE_HAS_NO_SHEETS = "Excel file has no sheets";
  private static final String ERROR_HORIZON_DOES_NOT_EXIST_IN_FILE = "Horizon {0} does not exist in file: {1}";
  private static final String ERROR_EXCEL_SHEET_IS_EMPTY = "Excel sheet is empty";

  private static final int MAX_ROWS_PER_YEAR = 8784;
  private static final String COLUMN_PREFIX = "Column";
  private static final String CSV_BOM = "\uFEFF";

  public TimeSeriesMatrix readFromTxt(Path filePath) throws IOException {
    return readFromTxt(filePath, true);
  }

  public TimeSeriesMatrix readFromTxt(Path filePath, boolean hasHeader) throws IOException {
    Objects.requireNonNull(filePath);

    Path actualPath = resolveExistingPath(filePath);

    try (var lines = Files.lines(actualPath)) {
      var allLines = lines.toList();
      if (allLines.isEmpty()) {
        throw TechnicalException.builder()
                .message(ERROR_FILE_IS_EMPTY)
                .build();
      }

      var iterator = allLines.iterator();
      String separator;
      String[] headerValues;

      if (hasHeader) {
        var firstLine = iterator.next().replace(CSV_BOM, "");
        separator = firstLine.contains(";") ? ";" : "\\s+";
        headerValues = firstLine.trim().split(separator);
      } else {
        // Peek at the first line to determine a separator without consuming it if possible,
        // clean the first line to remove BOM if present "\uFEFF"
        var firstLine = allLines.get(0).replace(CSV_BOM, "").trim();
        separator = firstLine.contains(";") ? ";" : "\\s+";
        var firstLineValues = firstLine.split(separator);
        headerValues = new String[firstLineValues.length];
        for (int i = 0; i < firstLineValues.length; i++) {
          headerValues[i] = COLUMN_PREFIX + i;
        }
      }

      var columnCount = headerValues.length;
      var actualRows = Math.min(MAX_ROWS_PER_YEAR, hasHeader ? allLines.size() - 1 : allLines.size());
      var data = new double[columnCount][actualRows];

      fillDataList(iterator, data, separator);

      var columns = new ArrayList<TimeSeriesMatrixColumn>(data.length);
      for (int j = 0; j < data.length; j++) {
        String colName = unquote(headerValues[j].trim());
        columns.add(new TimeSeriesMatrixColumn(colName.isEmpty() ? COLUMN_PREFIX + j : colName, data[j]));
      }

      return new TimeSeriesMatrix(columns);
    }
  }

  /**
   * Reads columns from a CSV file and produces a TimeSeriesMatrix.
   *
   * @param filePath    path to the CSV file
   * @param columnNames names of the columns to extract
   * @return TimeSeriesMatrix containing the requested columns, or empty matrix if not found
   * @throws IOException on I/O error
   */
  public TimeSeriesMatrix readColumnFromCsv(Path filePath, List<String> columnNames) throws IOException {
    Objects.requireNonNull(columnNames, "columnNames must not be null");
    return readSelectedColumnsFromCsv(filePath, new LinkedHashSet<>(columnNames));
  }

  /**
   * Reads a single column from a CSV file and produces a TimeSeriesMatrix.
   *
   * @param filePath   path to the CSV file
   * @param columnName name of the column to extract
   * @return TimeSeriesMatrix containing the requested column, or empty matrix if not found
   * @throws IOException on I/O error
   */
  public TimeSeriesMatrix readColumnFromCsv(Path filePath, String columnName) throws IOException {
    Objects.requireNonNull(columnName, "columnName must not be null");
    return readColumnFromCsv(filePath, List.of(columnName));
  }

  /**
   * Reads selected columns from a CSV file and produces a TimeSeriesMatrix.
   *
   * @param filePath             path to the CSV file
   * @param requiredColumnNames  names of the columns to extract (case-insensitive)
   * @return TimeSeriesMatrix containing the requested columns
   * @throws IOException on I/O error
   */
  public TimeSeriesMatrix readSelectedColumnsFromCsv(Path filePath, Set<String> requiredColumnNames) throws IOException {
    Objects.requireNonNull(filePath, "filePath must not be null");

    Set<String> requiredLower = normalizeRequiredColumnNames(requiredColumnNames);
    if (requiredLower.isEmpty()) {
      return new TimeSeriesMatrix(List.of());
    }

    Path actualPath = resolveExistingPath(filePath);

    try (var lines = Files.lines(actualPath)) {
      var allLines = lines.toList();
      if (allLines.isEmpty()) {
        throw TechnicalException.builder()
                .message(ERROR_FILE_IS_EMPTY)
                .build();
      }

      var iterator = allLines.iterator();
      var firstLine = iterator.next().replace(CSV_BOM, "").trim();
      char delimiter = detectDelimiter(firstLine);
      List<String> headerTokens = parseCsvLine(firstLine, delimiter);

      Map<Integer, String> selectedHeaders = filterSelectedHeaders(headerTokens, requiredLower);
      if (selectedHeaders.isEmpty()) {
        return new TimeSeriesMatrix(List.of());
      }

      int actualRows = Math.min(MAX_ROWS_PER_YEAR, allLines.size() - 1);
      Map<Integer, double[]> dataByColIndex = new HashMap<>();
      for (Integer colIdx : selectedHeaders.keySet()) {
        dataByColIndex.put(colIdx, new double[actualRows]);
      }

      for (int rowIndex = 0; iterator.hasNext() && rowIndex < actualRows; rowIndex++) {
        String line = iterator.next().replace(CSV_BOM, "").trim();
        if (line.isEmpty()) {
          continue;
        }
        List<String> values = parseCsvLine(line, delimiter);
        for (Map.Entry<Integer, double[]> entry : dataByColIndex.entrySet()) {
          int colIdx = entry.getKey();
          if (colIdx < values.size()) {
            entry.getValue()[rowIndex] = parseStringNumber(values.get(colIdx));
          } else {
            entry.getValue()[rowIndex] = 0.0;
          }
        }
      }

      return buildMatrix(selectedHeaders, dataByColIndex);
    }
  }

  /**
   * Reads a time series matrix from the specified sheet of an Excel file (.xlsx).
   * Each column in the sheet is interpreted as a series, and up to 8784 rows are read
   * (366 days x 24 hours, for leap years -> regular years only use 8760).
   * Non-numeric and blank cells are treated as 0.0; string numbers with comma are supported.
   */
  public TimeSeriesMatrix readFromXlsx(Path xlsxPath, String horizon, boolean hasHeader) throws IOException {
    Objects.requireNonNull(xlsxPath);
    requireFileExists(xlsxPath);
    try (OPCPackage pkg = OPCPackage.open(xlsxPath.toFile(), PackageAccess.READ)) {
      XSSFReader reader = new XSSFReader(pkg);
      StylesTable styles = reader.getStylesTable();
      ReadOnlySharedStringsTable sharedStrings = new ReadOnlySharedStringsTable(pkg);
      try (InputStream sheetInput = openSheetInputStream(reader, horizon, xlsxPath)) {
        AllColumnsSheetHandler handler = new AllColumnsSheetHandler(hasHeader);
        XMLReader parser = XMLHelper.newXMLReader();
        parser.setContentHandler(new XSSFSheetXMLHandler(
            styles, null, sharedStrings, handler, new DataFormatter(), false));
        parser.parse(new InputSource(sheetInput));
        return handler.toMatrix();
      }
    } catch (OpenXML4JException | SAXException | ParserConfigurationException e) {
      throw new IOException(e);
    }
  }

  /**
   * Reads only the requested columns from an Excel sheet (POI SAX) for large workboooks
   */
  public TimeSeriesMatrix readSelectedColumnsFromXlsx(Path xlsxPath, String horizon, Set<String> requiredColumnNames)
      throws IOException {
    Objects.requireNonNull(xlsxPath);

    Set<String> requiredLower = normalizeRequiredColumnNames(requiredColumnNames);
    if (requiredLower.isEmpty()) {
      return new TimeSeriesMatrix(List.of());
    }

    requireFileExists(xlsxPath);

    try (OPCPackage pkg = OPCPackage.open(xlsxPath.toFile(), PackageAccess.READ)) {
      XSSFReader reader = new XSSFReader(pkg);
      StylesTable styles = reader.getStylesTable();
      ReadOnlySharedStringsTable sharedStrings = new ReadOnlySharedStringsTable(pkg);

      try (InputStream sheetInput = openSheetInputStream(reader, horizon, xlsxPath)) {
        SelectedColumnsSheetHandler handler = new SelectedColumnsSheetHandler(requiredLower);
        XMLReader parser = XMLHelper.newXMLReader();
        parser.setContentHandler(new XSSFSheetXMLHandler(
            styles,
            null,
            sharedStrings,
            handler,
            new DataFormatter(),
            false
        ));
        parser.parse(new InputSource(sheetInput));
        return handler.toMatrix();
      }
    } catch (OpenXML4JException | SAXException | ParserConfigurationException e) {
      throw new IOException(e);
    }
  }

  public int countXlsxColumns(Path xlsxPath, String horizon) throws IOException {
    Objects.requireNonNull(xlsxPath);
    requireFileExists(xlsxPath);
    try (OPCPackage pkg = OPCPackage.open(xlsxPath.toFile(), PackageAccess.READ)) {
      XSSFReader xssfReader = new XSSFReader(pkg);
      StylesTable styles = xssfReader.getStylesTable();
      ReadOnlySharedStringsTable sharedStrings = new ReadOnlySharedStringsTable(pkg);
      try (InputStream sheetInput = openSheetInputStream(xssfReader, horizon, xlsxPath)) {
        ColumnCountingHandler handler = new ColumnCountingHandler();
        XMLReader parser = XMLHelper.newXMLReader();
        parser.setContentHandler(new XSSFSheetXMLHandler(
            styles, null, sharedStrings, handler, new DataFormatter(), false));
        parser.parse(new InputSource(sheetInput));
        return handler.getColumnCount();
      }
    } catch (OpenXML4JException | SAXException | ParserConfigurationException e) {
      throw new IOException(e);
    }
  }

  /**
   * Lists the sheet names of an Excel file (.xlsx), in workbook order.
   * Cheap because it doesnt parse row/cell content.
   */
  public List<String> listSheetNames(Path xlsxPath) throws IOException {
    Objects.requireNonNull(xlsxPath);
    requireFileExists(xlsxPath);
    try (OPCPackage pkg = OPCPackage.open(xlsxPath.toFile(), PackageAccess.READ)) {
      XSSFReader.SheetIterator iterator = (XSSFReader.SheetIterator) new XSSFReader(pkg).getSheetsData();
      List<String> names = new ArrayList<>();
      while (iterator.hasNext()) {
        try (InputStream sheetInput = iterator.next()) {
          names.add(iterator.getSheetName());
        }
      }
      return names;
    } catch (OpenXML4JException e) {
      throw new IOException(e);
    }
  }

  private static Path resolveExistingPath(Path filePath) throws IOException {
    Objects.requireNonNull(filePath);
    if (Files.exists(filePath)) {
      return filePath;
    }
    Path parent = filePath.getParent();
    if (parent != null && Files.exists(parent)) {
      String filename = filePath.getFileName().toString();
      try (Stream<Path> files = Files.list(parent)) {
        Optional<Path> match = files
            .filter(p -> p.getFileName().toString().equalsIgnoreCase(filename))
            .findFirst();
        if (match.isPresent()) {
          return match.get();
        }
      }
    }
    requireFileExists(filePath);
    return filePath;
  }

  private static void requireFileExists(Path xlsxPath) {
    if (!Files.exists(xlsxPath)) {
      throw TechnicalException.builder()
          .errorMessageArguments(List.of(xlsxPath.toString()))
          .message(ERROR_FILE_NOT_FOUND)
          .build();
    }
  }

  private InputStream openSheetInputStream(XSSFReader reader, String horizon, Path xlsxPath) throws IOException, OpenXML4JException {
    XSSFReader.SheetIterator iterator = (XSSFReader.SheetIterator) reader.getSheetsData();
    if (!iterator.hasNext()) {
      throw TechnicalException.builder()
              .message(ERROR_EXCEL_FILE_HAS_NO_SHEETS)
              .build();
    }

    if (horizon == null || horizon.isBlank()) {
      return iterator.next();
    }

    while (iterator.hasNext()) {
      InputStream candidate = iterator.next();
      String sheetName = iterator.getSheetName();
      if (horizon.equals(sheetName)) {
        return candidate;
      }
      candidate.close();
    }

    throw BusinessException.builder()
        .message(ERROR_HORIZON_DOES_NOT_EXIST_IN_FILE)
        .errorMessageArguments(List.of(horizon, xlsxPath.getFileName().toString()))
        .httpStatus(HttpStatus.BAD_REQUEST)
        .build();
  }

  private static char detectDelimiter(String line) {
    if (line.contains(";")) {
      return ';';
    } else if (line.contains(",")) {
      return ',';
    } else if (line.contains("\t")) {
      return '\t';
    }
    return ' ';
  }

  private static List<String> parseCsvLine(String line, char delimiter) {
    if (delimiter == ' ') {
      return Arrays.asList(line.split("\\s+"));
    }
    List<String> tokens = new ArrayList<>();
    StringBuilder sb = new StringBuilder();
    boolean inQuotes = false;
    for (int i = 0; i < line.length(); i++) {
      char c = line.charAt(i);
      if (c == '"') {
        inQuotes = !inQuotes;
      } else if (c == delimiter && !inQuotes) {
        tokens.add(sb.toString().trim());
        sb.setLength(0);
      } else {
        sb.append(c);
      }
    }
    tokens.add(sb.toString().trim());
    return tokens;
  }

  private static String unquote(String s) {
    if (s != null && s.startsWith("\"") && s.endsWith("\"") && s.length() >= 2) {
      return s.substring(1, s.length() - 1).trim();
    }
    return s;
  }

  /**
   * Returns the 0-based column index of an A1-style cell reference (e.g. "AB12" -> 27).
   * Avoids the regex-based {@link CellReference} parsing on the per-cell hot path.
   */
  private static int columnIndex(String cellReference) {
    int col = 0;
    int i = 0;
    int len = cellReference.length();
    while (i < len) {
      char c = cellReference.charAt(i);
      if (c < 'A' || c > 'Z') break;
      col = col * 26 + (c - 'A' + 1);
      i++;
    }
    if (i == 0) {
      return new CellReference(cellReference).getCol();
    }
    return col - 1;
  }

  /**
   * Parses string to double, handling null/empty/format errors
   */
  private static double parseStringNumber(String s) {
    if (s == null) return 0.0;
    s = unquote(s.trim());
    if (s.isEmpty()) return 0.0;
    try {
      return parseDouble(s);
    } catch (NumberFormatException e) {
      return 0.0;
    }
  }

  private static void fillDataList(Iterator<String> iterator, double[][] data, String separator) {
    var rowLimit = data.length > 0 ? data[0].length : 0;
    for (var rowIndex = 0; iterator.hasNext() && rowIndex < rowLimit; rowIndex++) {
      String line = iterator.next().replace(CSV_BOM, "").trim();
      String[] values = line.split(separator);
      for (var j = 0; j < values.length && j < data.length; j++) {
        data[j][rowIndex] = parseStringNumber(values[j]);
      }
    }
  }

  private static final class ColumnCountingHandler implements XSSFSheetXMLHandler.SheetContentsHandler {
    private int currentMaxColIndex = -1;
    private int columnCount = 0;
    private boolean rowHasCells;
    private boolean firstRowDone;

    @Override public void startRow(int rowNum) { currentMaxColIndex = -1; rowHasCells = false; }

    @Override
    public void cell(String cellReference, String formattedValue, XSSFComment comment) {
      if (cellReference == null || firstRowDone) return;
      int col = columnIndex(cellReference);
      if (col > currentMaxColIndex) currentMaxColIndex = col;
      rowHasCells = true;
    }

    @Override
    public void endRow(int rowNum) {
      if (!firstRowDone && rowHasCells) {
        columnCount = currentMaxColIndex + 1;
        firstRowDone = true;
      }
    }

    int getColumnCount() { return columnCount; }
  }

  private static final class AllColumnsSheetHandler implements XSSFSheetXMLHandler.SheetContentsHandler {
    private final boolean hasHeader;
    private final List<String> headerNames = new ArrayList<>();
    private final List<List<Double>> columnData = new ArrayList<>();
    private final Map<Integer, String> currentRowValues = new HashMap<>();
    private boolean currentRowHasCells;
    private boolean headerProcessed;
    private int dataRowIndex;

    private AllColumnsSheetHandler(boolean hasHeader) {
      this.hasHeader = hasHeader;
    }

    @Override
    public void startRow(int rowNum) {
      currentRowValues.clear();
      currentRowHasCells = false;
    }

    @Override
    public void endRow(int rowNum) {
      if (!currentRowHasCells) return;

      if (!headerProcessed) {
        processHeaderRow();
        return;
      }

      if (dataRowIndex >= MAX_ROWS_PER_YEAR) return;
      addCurrentRowToData();
      dataRowIndex++;
    }

    private void processHeaderRow() {
      int colCount = currentRowValues.isEmpty() ? 0
          : currentRowValues.keySet().stream().mapToInt(i -> i).max().orElse(-1) + 1;
      for (int i = 0; i < colCount; i++) {
        headerNames.add(resolveHeaderName(i));
      }
      for (int i = 0; i < headerNames.size(); i++) columnData.add(new ArrayList<>(MAX_ROWS_PER_YEAR));
      headerProcessed = true;
      if (!hasHeader) {
        addCurrentRowToData();
        dataRowIndex++;
      }
    }

    private String resolveHeaderName(int i) {
      if (!hasHeader) return COLUMN_PREFIX + i;
      String v = currentRowValues.get(i);
      return v != null && !v.trim().isEmpty() ? v.trim() : COLUMN_PREFIX + i;
    }

    private void addCurrentRowToData() {
      for (int i = 0; i < columnData.size(); i++)
        columnData.get(i).add(parseStringNumber(currentRowValues.get(i)));
    }

    @Override
    public void cell(String cellReference, String formattedValue, XSSFComment comment) {
      if (cellReference == null) return;
      int colIndex = columnIndex(cellReference);
      currentRowValues.put(colIndex, formattedValue);
      currentRowHasCells = true;
    }

    private TimeSeriesMatrix toMatrix() {
      if (!headerProcessed)
        throw TechnicalException.builder()
                .message(ERROR_EXCEL_SHEET_IS_EMPTY)
                .build();
      var columns = new ArrayList<TimeSeriesMatrixColumn>(headerNames.size());
      for (int i = 0; i < headerNames.size(); i++) {
        columns.add(new TimeSeriesMatrixColumn(headerNames.get(i), toPrimitiveArray(columnData.get(i))));
      }
      return new TimeSeriesMatrix(columns);
    }
  }

  private static final class SelectedColumnsSheetHandler implements XSSFSheetXMLHandler.SheetContentsHandler {
    private final Set<String> requiredLower;
    private final Map<Integer, String> selectedHeaders = new LinkedHashMap<>();
    private final Map<Integer, List<Double>> dataByColumnIndex = new HashMap<>();
    private final Map<Integer, String> currentRowValues = new HashMap<>();
    private boolean currentRowHasCells;
    private boolean headerInitialized;
    private int dataRowIndex;

    private SelectedColumnsSheetHandler(Set<String> requiredLower) {
      this.requiredLower = requiredLower;
    }

    @Override
    public void startRow(int rowNum) {
      currentRowValues.clear();
      currentRowHasCells = false;
    }

    @Override
    public void endRow(int rowNum) {
      if (!currentRowHasCells) {
        return;
      }

      if (!headerInitialized) {
        initializeSelectedHeaders();
        headerInitialized = true;
        return;
      }

      if (dataRowIndex >= MAX_ROWS_PER_YEAR) {
        return;
      }

      for (Map.Entry<Integer, String> entry : selectedHeaders.entrySet()) {
        String value = currentRowValues.get(entry.getKey());
        dataByColumnIndex.get(entry.getKey()).add(parseStringNumber(value));
      }
      dataRowIndex++;
    }

    @Override
    public void cell(String cellReference, String formattedValue, XSSFComment comment) {
      if (cellReference == null) {
        return;
      }

      int colIndex = columnIndex(cellReference);
      currentRowValues.put(colIndex, formattedValue);
      currentRowHasCells = true;
    }

    private void initializeSelectedHeaders() {
      for (Map.Entry<Integer, String> entry : currentRowValues.entrySet()) {
        String header = entry.getValue() != null ? unquote(entry.getValue().trim()) : "";
        if (!header.isEmpty() && requiredLower.contains(header.toLowerCase(Locale.ROOT))) {
          selectedHeaders.put(entry.getKey(), header);
          dataByColumnIndex.put(entry.getKey(), new ArrayList<>(MAX_ROWS_PER_YEAR));
        }
      }
    }

    private TimeSeriesMatrix toMatrix() {
      if (!headerInitialized) {
        throw TechnicalException.builder()
                .message(ERROR_EXCEL_SHEET_IS_EMPTY)
                .build();
      }

      var columns = selectedHeaders.entrySet().stream()
              .map(entry -> new TimeSeriesMatrixColumn(
                      entry.getValue(),
                      toPrimitiveArray(dataByColumnIndex.get(entry.getKey()))
              ))
              .collect(Collectors.toCollection(ArrayList::new));
      return new TimeSeriesMatrix(columns);
    }
  }

  private static Set<String> normalizeRequiredColumnNames(Set<String> requiredColumnNames) {
    if (requiredColumnNames == null) {
      return Set.of();
    }
    return requiredColumnNames.stream()
        .filter(Objects::nonNull)
        .map(String::trim)
        .filter(s -> !s.isEmpty())
        .map(s -> s.toLowerCase(Locale.ROOT))
        .collect(Collectors.toSet());
  }

  private static Map<Integer, String> filterSelectedHeaders(List<String> headerTokens, Set<String> requiredLower) {
    Map<Integer, String> selectedHeaders = new LinkedHashMap<>();
    for (int i = 0; i < headerTokens.size(); i++) {
      String rawHeader = unquote(headerTokens.get(i).trim());
      if (!rawHeader.isEmpty() && requiredLower.contains(rawHeader.toLowerCase(Locale.ROOT))) {
        selectedHeaders.put(i, rawHeader);
      }
    }
    return selectedHeaders;
  }

  private static TimeSeriesMatrix buildMatrix(Map<Integer, String> headers, Map<Integer, double[]> dataByColIndex) {
    List<TimeSeriesMatrixColumn> columns = headers.entrySet().stream()
            .map(entry -> new TimeSeriesMatrixColumn(
                    entry.getValue(),
                    dataByColIndex.get(entry.getKey())
            ))
            .collect(Collectors.toCollection(ArrayList::new));
    return new TimeSeriesMatrix(columns);
  }

  private static double[] toPrimitiveArray(List<Double> values) {
    if (values == null) {
      return new double[0];
    }
    double[] arr = new double[values.size()];
    for (int i = 0; i < arr.length; i++) {
      arr[i] = values.get(i);
    }
    return arr;
  }
}