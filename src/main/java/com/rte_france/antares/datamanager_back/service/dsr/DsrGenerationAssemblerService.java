package com.rte_france.antares.datamanager_back.service.dsr;

import com.rte_france.antares.datamanager_back.dto.DsrGenerationDTO;
import com.rte_france.antares.datamanager_back.repository.model.StudyEntity;
import com.rte_france.antares.datamanager_back.util.AreaNaming.AreaClusterKey;

import java.util.List;
import java.util.Map;

public interface DsrGenerationAssemblerService {

    Map<AreaClusterKey, DsrGenerationDTO> assembleDsrProperties(StudyEntity studyEntity);

    List<String> createMatrixDsrTsFiles(StudyEntity studyEntity);
}
