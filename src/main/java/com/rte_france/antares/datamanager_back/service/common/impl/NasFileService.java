package com.rte_france.antares.datamanager_back.service.common.impl;

import com.rte_france.antares.datamanager_back.configuration.AntaresDataManagerProperties;
import com.rte_france.antares.datamanager_back.exception.AntaresException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesMatrix;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesReader;
import com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesWriter;
import lombok.Getter;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Service;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Objects;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class NasFileService {
    private static final String ERROR_FILE_NOT_FOUND_OR_UNREADABLE = "Fichier non trouvé ou illisible : ";
    private static final String ERROR_INVALID_FILE_NAME = "Invalid file name: ";
    private static final String ERROR_OUTPUT_DIRECTORY_MUST_BE_RELATIVE_PATH = "Output directory must be a relative path: ";
    private static final String ERROR_PATH_OUTSIDE_NAS_DIRECTORY = "Path outside of the NAS directory: ";
    private static final String ERROR_UNSUPPORTED_INPUT_FORMAT = "Unsupported input format: ";
    private static final String ERROR_FAILED_TO_READ_TIME_SERIES_MATRIX_FROM_FILE = "Failed to read time series matrix from file: ";

    private final TimeSeriesReader reader;

    private static final String EXCEL_EXTENSION = ".xlsx";

    @Getter
    private final TimeSeriesWriter writer;


    private final AntaresDataManagerProperties antaresDataManagerProperties;

    /**
     * Loads a file as a resource.
     *
     * @param filename the name of the file to load
     * @return the loaded file as a Resource
     * @throws FileNotFoundException if the file is not found or is not readable
     */
    public Resource loadFile(String filename) throws FileNotFoundException {
        Path filePath = Path.of(antaresDataManagerProperties.getNasDirectory()).resolve(filename);
        Resource resource = UrlResource.from(filePath.toUri());

        if (resource.exists() || resource.isReadable()) {
            return resource;
        } else {
            throw TechnicalException.builder().message(ERROR_FILE_NOT_FOUND_OR_UNREADABLE + filename).build();
        }
    }

    /**
     * Saves a file with the given content.
     *
     * @param filename the name of the file to save
     * @param content  the content to save in the file
     * @throws IOException if an I/O error occurs or if the file name is invalid
     */
    public void saveFile(String filename, byte[] content, String outputDir) throws IOException, TechnicalException {
        Objects.requireNonNull(filename, "filename must not be null");
        Objects.requireNonNull(content, "content must not be null");

        if (filename.contains("..") || filename.isBlank()) {
            throw TechnicalException.builder()
                    .message(ERROR_INVALID_FILE_NAME + filename)
                    .build();
        }

        String nasDir = antaresDataManagerProperties.getNasDirectory();

        Path nasPath = Path.of(nasDir).toAbsolutePath().normalize();

        Path relativeOutputDir = Path.of(outputDir);
        if (relativeOutputDir.isAbsolute()) {
            throw TechnicalException.builder()
                    .message(ERROR_OUTPUT_DIRECTORY_MUST_BE_RELATIVE_PATH + outputDir)
                    .build();
        }

        Path targetDirectory = nasPath.resolve(relativeOutputDir).normalize();
        Path filePath = targetDirectory.resolve(filename).normalize();

        // Vérification que le fichier reste bien dans le répertoire NAS
        if (!filePath.startsWith(nasPath)) {
            throw TechnicalException.builder()
                    .message(ERROR_PATH_OUTSIDE_NAS_DIRECTORY + filePath)
                    .build();
        }

        // Création du dossier cible si nécessaire
        Files.createDirectories(targetDirectory);

        // Écriture du fichier
        Files.write(filePath, content, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }


    public String saveMatrixToNas(TimeSeriesMatrix matrix, String baseName, String outputDir) throws IOException {
        Objects.requireNonNull(matrix, "matrix must not be null");
        Objects.requireNonNull(baseName, "baseName must not be null");
        var outputFileName = generateUniqueFileName(baseName);
        saveMatrix(outputFileName, matrix, outputDir);
        return outputFileName;
    }

    public String saveMatrixToNasWithName(TimeSeriesMatrix matrix, String fileName, String outputDir) throws IOException {
        Objects.requireNonNull(matrix, "matrix must not be null");
        Objects.requireNonNull(fileName, "fileName must not be null");
        if (fileName.isBlank() || fileName.contains("..") || !Path.of(fileName).getFileName().toString().equals(fileName)) {
            throw TechnicalException.builder()
                    .message(ERROR_INVALID_FILE_NAME + fileName)
                    .build();
        }
        saveMatrix(fileName, matrix, outputDir);
        setFilePermissions(resolveNasPath(fileName, outputDir));
        return fileName;
    }
    
    /**
     * Saves a time series matrix read from the given path to NAS with a unique filename.
     *
     * @param inputPath Path to input .txt or .xlsx file
     * @param outputDir Output directory relative to NAS root
     * @param sheetName Optional sheet name (for Excel files)
     * @param hasHeader True if the file has a header row (for text/csv files)
     * @return Saved filename
     * @throws IOException on read/write failure
     */
    public String readAndSaveMatrixToNas(Path inputPath, String outputDir, String sheetName, boolean hasHeader) throws IOException {
        Objects.requireNonNull(inputPath, "inputPath must not be null");
        var name = inputPath.getFileName().toString().toLowerCase();
        TimeSeriesMatrix matrix;
        try {
            if (name.endsWith(".txt") || name.endsWith(".csv")) {
                matrix = reader.readFromTxt(inputPath, hasHeader);
            } else if (name.endsWith(EXCEL_EXTENSION)) {
                matrix = reader.readFromXlsx(inputPath, sheetName, hasHeader);
            } else {
                throw TechnicalException.builder()
                        .message(ERROR_UNSUPPORTED_INPUT_FORMAT + name)
                        .build();
            }
        } catch (AntaresException e) {
            throw e;
        } catch (Exception e) {
            String horizonInfo = name.endsWith(EXCEL_EXTENSION) && sheetName != null && !sheetName.isBlank()
                    ? ", horizon: " + sheetName : "";
            throw TechnicalException.builder()
                    .message(ERROR_FAILED_TO_READ_TIME_SERIES_MATRIX_FROM_FILE + inputPath.getFileName() + horizonInfo)
                    .cause(e)
                    .build();
        }
        var outputFileName = generateUniqueFileName(inputPath.getFileName().toString());
        saveMatrix(outputFileName, matrix, outputDir);
        setFilePermissions(resolveNasPath(outputFileName, outputDir));
        return outputFileName;
    }

    /**
     * Reads a time series matrix from the given path without saving it.
     *
     * @param inputPath Path to input .txt, .csv, or .xlsx file
     * @param sheetName Optional sheet name / horizon (for Excel files)
     * @return The parsed TimeSeriesMatrix
     */
    public TimeSeriesMatrix readMatrix(Path inputPath, String sheetName, String trajectoryType, String technology) {
        return readMatrix(inputPath, sheetName, true, trajectoryType, technology);
    }

    /**
     * Reads a time series matrix from the given path without saving it.
     *
     * @param inputPath Path to input .txt, .csv, or .xlsx file
     * @param sheetName Optional sheet name / horizon (for Excel files)
     * @param hasHeader True if the file has a header row (for text/csv files)
     * @return The parsed TimeSeriesMatrix
     */
    public TimeSeriesMatrix readMatrix(Path inputPath, String sheetName, boolean hasHeader, String trajectoryType, String technology) {
        Objects.requireNonNull(inputPath, "inputPath must not be null");
        var name = inputPath.getFileName().toString().toLowerCase();
        try {
            return readByExtension(inputPath, sheetName, hasHeader, name);
        } catch (AntaresException e) {
            throw e;
        } catch (Exception e) {
            throw TechnicalException.builder()
                    .message(buildErrorMessage(inputPath, sheetName, trajectoryType, technology, name))
                    .cause(e)
                    .build();
        }
    }

    private TimeSeriesMatrix readByExtension(Path inputPath, String sheetName,boolean hasHeader, String name) throws IOException {
        if (name.endsWith(".txt") || name.endsWith(".csv")) {
            return reader.readFromTxt(inputPath, hasHeader);
        } else if (name.endsWith(EXCEL_EXTENSION)) {
            return reader.readFromXlsx(inputPath, sheetName, hasHeader);
        } else {
            throw TechnicalException.builder()
                    .message(ERROR_UNSUPPORTED_INPUT_FORMAT + name)
                    .build();
        }
    }

    private String buildErrorMessage(Path inputPath, String sheetName, String trajectoryType, String technology, String name){
        String horizonInfo = name.endsWith(EXCEL_EXTENSION) && sheetName != null && !sheetName.isBlank()
                ? ", horizon: " + sheetName : "";
        String trajectoryTypeInfo = trajectoryType != null && !trajectoryType.isBlank() ? trajectoryType : "";
        String technologyInfo = technology != null && !technology.isBlank() ? technology : "";
        String extraInfo = trajectoryType != null && !trajectoryType.isBlank() && technology != null && !technology.isBlank() ? trajectoryTypeInfo + " " + technologyInfo + " ": "";
        return "Failed to read time series matrix from "+ extraInfo +"file: " + inputPath.getFileName() + horizonInfo;
    }

    public int countXlsxColumns(Path xlsxPath, String sheetName) throws IOException {
        return reader.countXlsxColumns(xlsxPath, sheetName);
    }

    /**
     * Saves pre-serialized Arrow bytes to NAS with a unique filename.
     * Use this when the same matrix is written multiple times to avoid re-serializing.
     *
     * @param data     pre-serialized bytes (from {@link com.rte_france.antares.datamanager_back.util.timeseries_manager.TimeSeriesWriter#writeToByteArray})
     * @param baseName base filename (extension will be replaced)
     * @param outputDir output directory relative to NAS root
     * @return the saved filename
     */
    public String saveMatrixBytesToNas(byte[] data, String baseName, String outputDir) throws IOException {
        Objects.requireNonNull(data, "data must not be null");
        Objects.requireNonNull(baseName, "baseName must not be null");
        var outputFileName = generateUniqueFileName(baseName);
        saveFile(outputFileName, data, outputDir);
        return outputFileName;
    }

    private String generateUniqueFileName(String baseName) {
        if (baseName.toLowerCase().endsWith("." + writer.getDefaultFileExtension())) {
            baseName = baseName.substring(0, baseName.length() - (writer.getDefaultFileExtension().length() + 1));
        }
        return baseName + "." + UUID.randomUUID() + "." + writer.getDefaultFileExtension();
    }

    private Path resolveNasPath(String filename, String outputDir) {
        String nasDir = antaresDataManagerProperties.getNasDirectory();
        Path nasPath = Path.of(nasDir).toAbsolutePath().normalize();
        Path relativeOutputDir = Path.of(outputDir);
        return nasPath.resolve(relativeOutputDir).resolve(filename).normalize();
    }

    private void saveMatrix(String fileName, TimeSeriesMatrix matrix, String outputDir) throws IOException {
        byte[] data = writer.writeToByteArray(matrix);
        saveFile(fileName, data, outputDir);
    }

    private void setFilePermissions(Path path) throws IOException {
        Files.setPosixFilePermissions(path, PosixFilePermissions.fromString("rw-------"));
    }

}