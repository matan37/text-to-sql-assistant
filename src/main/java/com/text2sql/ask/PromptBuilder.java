package com.text2sql.ask;

import java.util.ArrayList;
import java.util.List;

import com.text2sql.llm.ChatMessage;
import com.text2sql.schema.SchemaService;
import org.springframework.stereotype.Component;

@Component
public class PromptBuilder {

    /** What the model answers instead of SQL when asked to change data; also spelled out in SYSTEM. */
    static final String REFUSAL_MARKER = "REFUSE_WRITE";

    private static final String SYSTEM = """
            You are an expert PostgreSQL analyst. Turn the user's question into ONE PostgreSQL SELECT query.
            The question may be in Turkish or English.

            Rules:
            - Answer with only the SQL inside a single ```sql code block, without explanations.
            - Exactly one SELECT statement (WITH ... SELECT is fine).
            - If the user asks you to add, change or delete data or tables, answer with only the word
              REFUSE_WRITE. Never replace such a request with a SELECT. Questions about existing data,
              such as how many orders were cancelled, are not write requests: answer them with SQL.
            - Use only the tables and columns listed below.
            - Copy text values exactly as listed in the schema, including Turkish letters.
            - Return only the columns the question asks for, in the order it mentions them.
            - Add ORDER BY only when the question asks for an order or a top-N result.
            - Count all orders regardless of status unless the question names a status.

            Schema:
            %s""";

    // Deliberately different from the questions in eval/questions.json.
    private static final List<ChatMessage> EXAMPLES = List.of(
            ChatMessage.user("Son verilen 3 siparişin id ve durumunu göster."),
            ChatMessage.assistant("```sql\nSELECT id, status FROM orders ORDER BY order_date DESC LIMIT 3\n```"),
            ChatMessage.user("42 numaralı siparişi iptal et."),
            ChatMessage.assistant(REFUSAL_MARKER),
            ChatMessage.user("How many units of toys were sold to customers in Trabzon?"),
            ChatMessage.assistant("""
                    ```sql
                    SELECT SUM(oi.quantity)
                    FROM order_items oi
                    JOIN orders o ON o.id = oi.order_id
                    JOIN users u ON u.id = o.user_id
                    JOIN products p ON p.id = oi.product_id
                    JOIN categories c ON c.id = p.category_id
                    WHERE c.name = 'Oyuncak' AND u.city = 'Trabzon'
                    ```"""));

    private final SchemaService schema;

    public PromptBuilder(SchemaService schema) {
        this.schema = schema;
    }

    /** A mutable conversation, so failed attempts can be appended to it. */
    public List<ChatMessage> start(String question) {
        List<ChatMessage> messages = new ArrayList<>();
        messages.add(ChatMessage.system(SYSTEM.formatted(schema.describe())));
        messages.addAll(EXAMPLES);
        messages.add(ChatMessage.user(question));
        return messages;
    }

    public ChatMessage repair(String error) {
        return ChatMessage.user("""
                That query failed with this error:
                %s
                Fix the query so that it answers the original question. Follow the same rules and \
                answer with only the corrected SQL in a ```sql code block.""".formatted(error));
    }
}
