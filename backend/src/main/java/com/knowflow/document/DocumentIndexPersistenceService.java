package com.knowflow.document;

import com.knowflow.retrieval.DocumentChunkMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;

@Service
public class DocumentIndexPersistenceService {

    private final EmbeddingStage stage;
    private final IngestRelay relay;
    private final DocumentChunkMapper chunkMapper;
    private final DocumentMapper documentMapper;
    private final DocumentVersionMapper versionMapper;
    private final IngestionTaskMapper taskMapper;
    private final IndexSignatureService signatureService;

    public DocumentIndexPersistenceService(
            EmbeddingStage stage, IngestRelay relay, DocumentChunkMapper chunkMapper,
            DocumentMapper documentMapper,
            DocumentVersionMapper versionMapper,
            IngestionTaskMapper taskMapper,
            IndexSignatureService signatureService
    ) {
        this.relay=relay;this.stage=stage;
        this.chunkMapper = chunkMapper;
        this.documentMapper = documentMapper;
        this.versionMapper = versionMapper;
        this.taskMapper = taskMapper;
        this.signatureService = signatureService;
    }

    /**
     * 原子替换索引。
     *
     * delete old chunks + insert new chunks + READY 状态
     * 在同一个数据库事务中完成。
     */
    @Transactional
    public void commit(
            IngestRelay.Claim claim,
            int total
    ) {
        if(!relay.owns(claim))return;
        var message=claim.message();
        chunkMapper.deleteByVersion(message.versionId());
        stage.promote(claim,signatureService.current(),total);
        if(!relay.retire(claim))throw new IllegalStateException("lease expired during promotion");

        OffsetDateTime now = OffsetDateTime.now();

        DocumentVersionEntity version = versionMapper.selectById(message.versionId());
        if (version == null) {
            throw new IllegalStateException("文档版本不存在: " + message.versionId());
        }

        version.setStatus("READY");
        version.setErrorMessage(null);
        version.setIndexSignature(signatureService.current());
        version.setIndexedAt(now);
        versionMapper.updateById(version);

        DocumentEntity document = documentMapper.selectById(message.documentId());
        if (document == null) {
            throw new IllegalStateException("文档不存在: " + message.documentId());
        }

        /*
         * 只有当前版本仍是这个 version 时，才更新 document 状态。
         * 为未来真正的多版本上传预留并发安全。
         */
        if (message.versionId().equals(document.getCurrentVersionId())) {
            document.setStatus("READY");
            document.setUpdatedAt(now);
            documentMapper.updateById(document);
        }

        IngestionTaskEntity task = taskMapper.selectById(message.taskId());
        if (task != null) {
            task.setStatus("COMPLETED");
            task.setProgress(100);
            task.setErrorMessage(null);
            task.setUpdatedAt(now);
            if (task.getStartedAt() == null) {
                task.setStartedAt(now);
            }
            task.setFinishedAt(now);
            taskMapper.updateById(task);
        }
    }

    /**
     * 失败只更新状态。
     *
     * 不删除旧 chunks，不清空上一次成功的 indexSignature/indexedAt，
     * 方便排障和后续重试。
     */
    @Transactional
    public void fail(
            IngestRelay.Claim claim,
            Exception ex
    ) {
        if(!relay.retire(claim))return;
        var message=claim.message();
        String error = "索引未完成，请检查文件和嵌入服务后重试 ("+ex.getClass().getSimpleName()+")";

        OffsetDateTime now = OffsetDateTime.now();

        IngestionTaskEntity task = taskMapper.selectById(message.taskId());
        if (task != null) {
            task.setRetryCount(
                    (task.getRetryCount() == null ? 0 : task.getRetryCount()) + 1
            );
            task.setStatus("FAILED");
            task.setErrorMessage(error);
            task.setUpdatedAt(now);
            task.setFinishedAt(now);
            taskMapper.updateById(task);
        }

        DocumentVersionEntity version = versionMapper.selectById(message.versionId());
        if (version != null) {
            boolean unchanged=signatureService.current().equals(version.getIndexSignature()) && version.getIndexedAt()!=null;
            version.setStatus(unchanged?"READY":"FAILED");
            version.setErrorMessage(error);
            versionMapper.updateById(version);
        }

        DocumentEntity document = documentMapper.selectById(message.documentId());
        if (
                document != null
                        && message.versionId().equals(document.getCurrentVersionId())
        ) {
            document.setStatus(version!=null && "READY".equals(version.getStatus())?"READY":"FAILED");
            document.setUpdatedAt(now);
            documentMapper.updateById(document);
        }
    }
}