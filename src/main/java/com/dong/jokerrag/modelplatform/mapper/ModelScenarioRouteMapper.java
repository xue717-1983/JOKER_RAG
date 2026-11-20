package com.dong.jokerrag.modelplatform.mapper;

import com.dong.jokerrag.modelplatform.model.entity.ModelScenarioRouteEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface ModelScenarioRouteMapper {
    int insert(ModelScenarioRouteEntity entity);
    int upsert(ModelScenarioRouteEntity entity);
    ModelScenarioRouteEntity selectFormalRouteByScenario(@Param("scenario") String scenario);
}
