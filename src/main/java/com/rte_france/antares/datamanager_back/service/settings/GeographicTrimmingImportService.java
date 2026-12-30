package com.rte_france.antares.datamanager_back.service.settings;

import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.repository.model.TrajectoryEntity;

import java.io.IOException;

public interface GeographicTrimmingImportService {

    /**
     * Imports a geographic trimming file ({@code geographic_<name>.xlsx}) as a new trajectory version.
     *
     * @param trajectoryToUse the file name without its {@code .xlsx} extension (e.g. {@code geographic_BP23_A_ref})
     * @return the saved trajectory
     * @throws BusinessException 400 if the file is missing or outside the trimming folder,
     *                           409 if its latest version was imported with the same content
     * @throws IOException       if the file cannot be read
     */
    TrajectoryEntity importGeographicTrimming(String trajectoryToUse) throws IOException;
}
