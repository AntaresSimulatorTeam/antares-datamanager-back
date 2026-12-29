package com.rte_france.antares.datamanager_back.configuration;

import lombok.Getter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Configuration;

@Getter
@Configuration
@EnableCaching
public class AntaresDataManagerProperties {

    @Value("${antares.datamanager.trajectory.file.path}")
    public String trajectoryFilePath;

    @Value("${antares.datamanager.area.directory}")
    public String areaDirectory;

    @Value("${antares.datamanager.area.me.directory}")
    public String areaMeDirectory;

    @Value("${antares.datamanager.link.directory}")
    public String linkDirectory;

    @Value("${antares.datamanager.link.me.directory}")
    public String linkMeDirectory;

    @Value("${antares.datamanager.thermal.cost.directory}")
    public String thermalCostDirectory;

    @Value("${antares.datamanager.thermal.economic.directory}")
    public String thermalEconomicDirectory;

    @Value("${antares.datamanager.thermal.capacity.directory}")
    public String thermalCapacityDirectory;

    @Value("${antares.datamanager.thermal.parameter.directory}")
    public String thermalParameterDirectory;

    @Value("${antares.datamanager.thermal.parameter.modulation.directory}")
    public String thermalModulationParameterDirectory;

    @Value("${antares.datamanager.load.directory}")
    public String loadDirectory;

    @Value("${antares.datamanager.load.me.directory}")
    public String loadMeDirectory;

    @Value("${antares.datamanager.sts.directory}")
    public String stsDirectory;

    @Value("${antares.datamanager.sts.me.directory}")
    public String stsMeDirectory;

    @Value("${antares.datamanager.sts.me.series.directory}")
    public String stsMeSeriesDirectory;

    @Value("${antares.datamanager.dsr.cluster.directory}")
    public String dsrDirectory;

    @Value("${antares.datamanager.dsr.capacity.modulation.directory}")
    public String dsrCapacityDirectory;

    @Value("${antares.datamanager.load.output.directory}")
    public String outputLoadDirectory;

    @Value("${antares.datamanager.thermal.modulation.output.directory}")
    public String paramModulationOutputDirectory;

    @Value("${antares.datamanager.dsr.ts.output.directory}")
    public String dsrModulationTsOutputDirectory;

    @Value("${antares.datamanager.misc.ts.output.directory}")
    public String miscGenTsOutputDirectory;

    @Value("${antares.datamanager.study.json.output.directory}")
    public String studyJsonOutputDirectory;

    @Value("${pegase.nas.directory}")
    public String nasDirectory;

    @Value("${peagse.genarator.host.url}")
    public String generatorHostUrl;

    @Value("${antares.datamanager.sts.ts.output.directory}")
    public String stsTsOutputDirectory;

    @Value("${antares.datamanager.misc.capacity.directory}")
    public String miscCapacityDirectory;

    @Value("${antares.datamanager.misc.load.directory}")
    public String miscLoadDirectory;

    @Value("${antares.datamanager.res.capacity.directory}")
    public String resCapacityDirectory;

    @Value("${antares.datamanager.res.load.directory}")
    public String resLoadDirectory;

    @Value("${antares.datamanager.res.distribution.directory}")
    public String resDistributionDirectory;

    @Value("${antares.datamanager.res.ts.output.directory}")
    public String resTsOutputDirectory;

    @Value("${antares.datamanager.hydro.series.directory}")
    public String hydroSeriesDirectory;

    @Value("${antares.datamanager.hydro.parameters.directory}")
    public String hydroParametersDirectory;

    @Value("${antares.datamanager.hydro.ts.output.directory}")
    public String hydroTsOutputDirectory;

    @Value("${antares.datamanager.psp.series.directory}")
    public String pspSeriesDirectory;

    @Value("${antares.datamanager.psp.parameters.directory}")
    public String pspParametersDirectory;

    @Value("${antares.datamanager.hydro.capacity.me.directory}")
    public String hydroCapacityMeDirectory;

    @Value("${antares.datamanager.hydro.parameters.me.directory}")
    public String hydroParametersMeDirectory;

    @Value("${antares.datamanager.hydro.reservoir.levels.me.directory}")
    public String hydroReservoirLevelsMeDirectory;

    @Value("${antares.datamanager.hydro.time.series.me.directory}")
    public String hydroTimeSeriesMeDirectory;

    @Value("${antares.datamanager.hydro.water.values.me.directory}")
    public String hydroWaterValuesMeDirectory;

    @Value("${antares.datamanager.hydro.me.output.directory}")
    public String hydroMeOutputDirectory;

    @Value("${antares.datamanager.nuclear.modulation.directory}")
    public String nuclearModulationDirectory;

    @Value("${antares.datamanager.nuclear.talon.directory}")
    public String nuclearTalonDirectory;

    @Value("${antares.datamanager.nuclear.epr.directory}")
    public String nuclearEprDirectory;

    @Value("${antares.datamanager.nuclear.lt.directory}")
    public String nuclearLtDirectory;

    @Value("${antares.datamanager.nuclear.smr.directory}")
    public String nuclearSmrDirectory;

    @Value("${antares.datamanager.settings.directory}")
    public String trajectorySettingsDirectory;

    @Value("${antares.datamanager.nuclear.modulation.ts.output.directory}")
    public String nuclearModulationTsOutputDirectory;

    @Value("${antares.datamanager.nuclear.talon.ts.output.directory}")
    public String nuclearTalonTsOutputDirectory;

    @Value("${antares.datamanager.nuclear.availability.ts.output.directory}")
    public String nuclearAvailabilityTsOutputDirectory;

    @Value("${antares.datamanager.adequacy.directory}")
    public String adequacyDirectory;

    @Value("${antares.datamanager.flowbased.directory}")
    public String flowbasedDirectory;

    @Value("${antares.datamanager.scenario.builder.directory}")
    public String scenarioBuilderDirectory;

    @Value("${antares.datamanager.geographic.trimming.directory}")
    public String geographicTrimmingDirectory;

    @Value("${antares.datamanager.thematic.trimming.directory}")
    public String thematicTrimmingDirectory;

    @Value("${antares.datamanager.p2g.directory}")
    public String p2gDirectory;
    
    @Value("${antares.datamanager.p2g.market.modulation.directory}")
    public String p2gMarketModulationDirectory;
    
    @Value("${antares.datamanager.p2g.market.modulation.output.directory}")
    public String p2gMarketModulationOutputDirectory;

    @Value("${antares.datamanager.constraint.me.directory}")
    public String constraintMeDirectory;

    @Value("${antares.datamanager.efficiency.me.directory}")
    public String efficiencyMeDirectory;

    @Value("${antares.datamanager.thermal.me.directory}")
    public String thermalMeDirectory;

    @Value("${antares.datamanager.thermal.me.marginal.cost.modulation.directory}")
    public String thermalMeMarginalCostModulationDirectory;

    @Value("${antares.datamanager.thermal.me.market.bid.cost.modulation.directory}")
    public String thermalMeMarketBidCostModulationDirectory;

    @Value("${antares.datamanager.thermal.me.must.run.modulation.directory}")
    public String thermalMeMustRunModulationDirectory;

    @Value("${antares.datamanager.thermal.me.capacity.modulation.directory}")
    public String thermalMeCapacityModulationDirectory;

    @Value("${antares.datamanager.thermal.me.modulation.output.directory}")
    public String thermalMeModulationOutputDirectory;
}
