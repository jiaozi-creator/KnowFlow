package com.knowflow.document;

import com.knowflow.ai.EmbeddingProvider;
import com.knowflow.config.RabbitConfig;
import com.knowflow.storage.MinioStorageService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.time.OffsetDateTime;
import java.util.List;

@Component
@ConditionalOnProperty(
        name = "knowflow.worker.enabled",
        havingValue = "true",
        matchIfMissing = true
)
public class DocumentIngestionWorker {

    private static final Logger log =
            LoggerFactory.getLogger(DocumentIngestionWorker.class);

    private final MinioStorageService storage;
    private final DocumentParserService parser;
    private final TextChunker chunker;
    private final EmbeddingProvider embeddingProvider;
    private final IngestRelay relay;
    private final EmbeddingStage stage;
    private final IndexSignatureService signatures;
    private final DocumentIndexPersistenceService persistenceService;

    public DocumentIngestionWorker(
            MinioStorageService storage,
            DocumentParserService parser,
            TextChunker chunker,
            EmbeddingProvider embeddingProvider,
            IngestRelay relay, EmbeddingStage stage, IndexSignatureService signatures,
            DocumentIndexPersistenceService persistenceService
    ) {
        this.storage = storage;
        this.parser = parser;
        this.chunker = chunker;
        this.embeddingProvider = embeddingProvider;
        this.relay = relay; this.stage=stage; this.signatures=signatures;
        this.persistenceService = persistenceService;
    }

    @RabbitListener(queues = RabbitConfig.INGESTION_QUEUE)
    public void consume(DocumentIngestionMessage wakeup) {
        var claimed=relay.claim(wakeup.taskId());
        if(claimed.isEmpty())return;
        var claim=claimed.get();
        var message=claim.message();
        try {
            if(claim.generation()>4){
                persistenceService.fail(claim,new IllegalStateException("interruption budget exhausted"));
                return;
            }
            relay.progress(claim,"PARSING",10);
            byte[] bytes;
            try (InputStream input = storage.get(message.objectKey())) {
                bytes = input.readAllBytes();
            }

            ParsedDocument parsed =
                    parser.parse(bytes, message.originalFilename());

            relay.progress(claim,"CHUNKING",35);

            List<TextChunker.Chunk> chunks =
                    chunker.chunk(parsed);

            if (chunks.isEmpty()) {
                throw new IllegalStateException(
                        "未提取到有效文本，扫描版 PDF 请在后续版本接入 OCR"
                );
            }

            String signature=signatures.current();
            int total=chunks.size();
            for(int offset=0;offset<total;offset+=10) {
                int end=Math.min(total,offset+10);
                var batch=chunks.subList(offset,end);
                if(!stage.reusable(message.taskId(),signature,batch)){
                    var vectors=embeddingProvider.embed(batch.stream().map(TextChunker.Chunk::content).toList());
                    stage.checkpoint(claim,signature,batch,vectors);
                }
                relay.progress(claim,"EMBEDDING",40+(int)(55L*end/total));
            }
            persistenceService.commit(claim,total);
        }catch(Exception ex){
            log.warn("Ingest task={} generation={} failure={}",message.taskId(),claim.generation(),ex.getClass().getSimpleName());
            if(!(ex instanceof IllegalArgumentException) && relay.retry(claim))return;
            persistenceService.fail(claim,ex);
        }
    }
}
