package com.rte_france.antares.datamanager_back.service.study;

import com.rte_france.antares.datamanager_back.exception.BusinessException;
import com.rte_france.antares.datamanager_back.exception.TechnicalException;


public interface StudyGeneratorService {

    void buildJsonForStudyGeneration(Integer studyId) throws TechnicalException;

    void callGenerateStudyService(Integer studyId) throws BusinessException;

}
