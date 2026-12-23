package com.knowflow.agent;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ToolPlannerTest {
    final ObjectMapper json=new ObjectMapper();
    final ToolPlanner planner=new ToolPlanner(null,json);
    @Test void parseCalls() throws Exception {
        var call=Map.of("function",Map.of("name","literal_search","arguments","{\"value\":\"交付\"}"));
        var data=Map.of("choices",List.of(Map.of("message",Map.of("tool_calls",List.of(call)))));
        assertEquals("交付",planner.parse(json.writeValueAsString(data)).value());
        assertThrows(IllegalArgumentException.class,()->planner.parse("{}"));
        var multi=Map.of("choices",List.of(Map.of("message",Map.of("tool_calls",List.of(call,call)))));
        assertThrows(IllegalArgumentException.class,()->planner.parse(json.writeValueAsString(multi)));
    }
}
