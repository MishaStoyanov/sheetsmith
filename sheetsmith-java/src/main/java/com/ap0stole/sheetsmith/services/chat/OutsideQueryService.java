package com.ap0stole.sheetsmith.services.chat;

import com.ap0stole.sheetsmith.configs.ConditionalOnChatEnabled;
import com.ap0stole.sheetsmith.domain.entity.DocumentSession;
import com.ap0stole.sheetsmith.domain.exception.ApiException;
import com.ap0stole.sheetsmith.domain.exception.ErrorCode;
import com.ap0stole.sheetsmith.services.DocumentSessionService;
import com.ap0stole.sheetsmith.services.excel.access.AccessPolicy;
import com.ap0stole.sheetsmith.services.excel.access.ModelCopy;
import lombok.RequiredArgsConstructor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.util.Map;

/**
 * The chat's read-only tools for a model this instance does not run. Where that model is cannot be
 * known, so it is treated as one in the cloud whatever the settings say about our own.
 */
@Service
@RequiredArgsConstructor
@ConditionalOnChatEnabled
public class OutsideQueryService {

    private final DocumentSessionService sessions;
    private final ChatToolRegistry tools;

    public Object ask(String sessionId, String tool, Map<String, Object> args) {
        if (!tools.isKnown(tool) || tools.isMutating(tool)) {
            throw new ApiException(ErrorCode.VALIDATION_ERROR, "No such query tool: " + tool, "tool");
        }
        DocumentSession session = sessions.require(sessionId);
        AccessPolicy policy = sessions.outsidePolicy(session);
        try (InputStream in = Files.newInputStream(sessions.currentPath(session));
             XSSFWorkbook workbook = ModelCopy.open(in, policy)) {
            ToolInvocation result = tools.invoke(workbook, tool, args, policy.mode());
            if (!result.success()) {
                throw new ApiException(ErrorCode.VALIDATION_ERROR, result.error());
            }
            return result.data();
        } catch (IOException e) {
            throw new ApiException(ErrorCode.PROCESSING_ERROR, "Could not read the document: " + e.getMessage());
        }
    }
}
