package io.kory.openai.responses.dto.streaming

import io.kory.openai.responses.io.items.OpenAIResponsesFunctionCall
import io.kory.openai.responses.io.items.OpenAIResponsesOutputMessage
import io.kory.openai.responses.io.items.OpenAIResponsesWebSearchCall
import io.kory.openai.responses.io.streaming.OpenAIResponseShellCallOutcome
import io.kory.openai.responses.io.streaming.OpenAIResponseShellCallOutput
import io.kory.openai.responses.message.content.OpenAIResponseOutputContent
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

internal class OpenAIResponseStreamEventTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun decode(jsonStr: String): OpenAIResponseStreamEvent =
        json.decodeFromString(OpenAIResponseStreamEvent.serializer(), jsonStr.trimIndent())

    /* ====================== lifecycle ====================== */

    @Test
    fun testCreatedEvent() {
        val event = decode(
            """{"type":"response.created","sequence_number":1,
                "response":{"id":"resp_1","output":[]}}"""
        )

        val created = assertIs<OpenAIResponseStreamEvent.Created>(event)
        assertEquals("response.created", event.type)
        assertEquals(1, event.sequenceNumber)
        assertEquals("resp_1", created.response.id)
        assertEquals("resp_1", event.response.id)
        assertNull(event.item)
        assertNull(event.text)
        assertNull(event.reasoning)
        assertNull(event.toolCall)
        assertTrue(!event.isTerminal)
    }

    @Test
    fun testTerminalEvents() {
        for (type in listOf("response.completed", "response.failed", "response.incomplete")) {
            val event = decode("""{"type":"$type","sequence_number":2,"response":{"id":"resp_1","output":[]}}""")
            assertTrue(event.isTerminal, "$type must be terminal")
            assertNotNull(event.response)
        }
    }

    @Test
    fun testQueuedEvent() {
        val event = decode("""{"type":"response.queued","sequence_number":0,"response":{"id":"resp_1","output":[]}}""")
        assertIs<OpenAIResponseStreamEvent.Queued>(event)
        assertTrue(!event.isTerminal)
    }

    /* ====================== text ====================== */

    @Test
    fun testOutputTextDelta() {
        val event = decode(
            """{"type":"response.output_text.delta","item_id":"msg_1","output_index":0,"content_index":0,
                "delta":"Hel","sequence_number":3,"logprobs":[]}"""
        )

        val delta = assertIs<OpenAIResponseStreamEvent.OutputTextDelta>(event)
        assertEquals("Hel", delta.delta)
        assertEquals("Hel", event.text)
        assertNull(event.reasoning)
        assertNull(event.toolCall)
        assertEquals(3, event.sequenceNumber)
    }

    @Test
    fun testOutputTextDone() {
        val event = decode(
            """{"type":"response.output_text.done","item_id":"msg_1","output_index":0,"content_index":0,
                "text":"Hello","sequence_number":4,"logprobs":[]}"""
        )

        assertEquals("Hello", event.text)
    }

    @Test
    fun testOutputTextDeltaWithLogprobs() {
        val event = decode(
            """{"type":"response.output_text.delta","item_id":"msg_1","output_index":0,"content_index":0,
                "delta":"Hi","sequence_number":1,
                "logprobs":[{"token":"Hi","logprob":-0.1,"top_logprobs":[{"token":"Hi","logprob":-0.1}]}]}"""
        )

        val delta = assertIs<OpenAIResponseStreamEvent.OutputTextDelta>(event)
        assertEquals(1, delta.logprobs.size)
        assertEquals("Hi", delta.logprobs.first().token)
        assertEquals(-0.1, delta.logprobs.first().logprob)
        assertEquals("Hi", delta.logprobs.first().topLogprobs.first().token)
    }

    @Test
    fun testContentPartAddedText() {
        val event = decode(
            """{"type":"response.content_part.added","item_id":"msg_1","output_index":0,"content_index":0,
                "sequence_number":1,"part":{"type":"output_text","text":"Hi"}}"""
        )

        assertEquals("Hi", event.text)
        val added = assertIs<OpenAIResponseStreamEvent.ContentPartAdded>(event)
        assertIs<OpenAIResponseOutputContent.ResponseOutputText>(added.part)
    }

    @Test
    fun testRefusalEvents() {
        val delta = decode(
            """{"type":"response.refusal.delta","item_id":"msg_1","output_index":0,"content_index":0,
                "delta":"No","sequence_number":1}"""
        )
        assertEquals("No", delta.text)

        val done = decode(
            """{"type":"response.refusal.done","item_id":"msg_1","output_index":0,"content_index":0,
                "refusal":"No way","sequence_number":2}"""
        )
        assertEquals("No way", done.text)
    }

    @Test
    fun testAnnotationAdded() {
        val event = decode(
            """{"type":"response.output_text.annotation.added","item_id":"msg_1","output_index":0,
                "content_index":0,"annotation_index":0,"sequence_number":5,
                "annotation":{"type":"url_citation","url":"https://example.com","title":"Example",
                "start_index":0,"end_index":3}}"""
        )

        val annotation = assertIs<OpenAIResponseStreamEvent.OutputTextAnnotationAdded>(event)
        assertEquals("url_citation", annotation.annotation?.jsonObject?.get("type")?.jsonPrimitive?.content)
        assertEquals("https://example.com", annotation.annotation?.jsonObject?.get("url")?.jsonPrimitive?.content)
        assertNull(event.text)
    }

    /* ====================== reasoning ====================== */

    @Test
    fun testReasoningSummaryTextDelta() {
        val event = decode(
            """{"type":"response.reasoning_summary_text.delta","item_id":"rs_1","output_index":0,
                "summary_index":0,"delta":"Thinking","sequence_number":1}"""
        )

        assertEquals("Thinking", event.reasoning)
        assertEquals("Thinking", event.text)
    }

    @Test
    fun testReasoningTextDone() {
        val event = decode(
            """{"type":"response.reasoning_text.done","item_id":"rs_1","output_index":0,
                "content_index":0,"text":"deep thought","sequence_number":2}"""
        )

        assertEquals("deep thought", event.reasoning)
        assertEquals("deep thought", event.text)
    }

    @Test
    fun testReasoningSummaryPartAdded() {
        val event = decode(
            """{"type":"response.reasoning_summary_part.added","item_id":"rs_1","output_index":0,
                "summary_index":0,"sequence_number":1,"part":{"type":"summary_text","text":"summary"}}"""
        )

        assertEquals("summary", event.reasoning)
        assertEquals("summary", event.text)
    }

    /* ====================== tool calls ====================== */

    @Test
    fun testFunctionCallArgumentsDelta() {
        val event = decode(
            """{"type":"response.function_call_arguments.delta","item_id":"fc_1","output_index":0,
                "delta":"{\"city\":","sequence_number":1}"""
        )

        val toolCall = assertNotNull(event.toolCall)
        assertEquals("function_call", toolCall.type)
        assertEquals("fc_1", toolCall.itemId)
        assertEquals("{\"city\":", toolCall.arguments)
    }

    @Test
    fun testFunctionCallArgumentsDone() {
        val event = decode(
            """{"type":"response.function_call_arguments.done","item_id":"fc_1","output_index":0,
                "arguments":"{\"city\":\"Paris\"}","sequence_number":2}"""
        )

        assertEquals("{\"city\":\"Paris\"}", event.toolCall?.arguments)
    }

    @Test
    fun testCustomToolCallInputDelta() {
        val event = decode(
            """{"type":"response.custom_tool_call_input.delta","item_id":"ct_1","output_index":0,
                "delta":"raw ","sequence_number":1}"""
        )

        assertEquals("custom_tool_call", event.toolCall?.type)
        assertEquals("raw ", event.toolCall?.input)
    }

    @Test
    fun testMcpCallArgumentsDone() {
        val event = decode(
            """{"type":"response.mcp_call_arguments.done","item_id":"mc_1","output_index":0,
                "arguments":"{}","sequence_number":2}"""
        )

        assertEquals("mcp_call", event.toolCall?.type)
        assertEquals("{}", event.toolCall?.arguments)
    }

    @Test
    fun testCodeInterpreterCodeDelta() {
        val event = decode(
            """{"type":"response.code_interpreter_call_code.delta","item_id":"ci_1","output_index":0,
                "delta":"print(1)","sequence_number":1}"""
        )

        assertEquals("code_interpreter_call", event.toolCall?.type)
        assertEquals("print(1)", event.toolCall?.code)
    }

    @Test
    fun testShellCallCommandDelta() {
        val event = decode(
            """{"type":"response.shell_call_command.delta","output_index":0,"command_index":0,
                "delta":"ls -la","sequence_number":1}"""
        )

        assertEquals("local_shell_call", event.toolCall?.type)
        assertEquals("ls -la", event.toolCall?.command)
    }

    @Test
    fun testShellCallOutputContentDone() {
        val event = decode(
            """{"type":"response.shell_call_output_content.done","item_id":"sh_1","output_index":0,
                "command_index":0,"sequence_number":3,
                "output":[{"outcome":{"type":"exit","exit_code":0},"stdout":"file.txt","stderr":""}]}"""
        )

        val done = assertIs<OpenAIResponseStreamEvent.ShellCallOutputContentDone>(event)
        assertEquals("local_shell_call", event.toolCall.type)
        assertEquals(1, done.output.size)
        assertEquals("file.txt", done.output.first().stdout)
        val exit = assertIs<OpenAIResponseShellCallOutcome.Exit>(done.output.first().outcome)
        assertEquals(0, exit.exitCode)
    }

    @Test
    fun testOutputItemAddedFunctionCall() {
        val event = decode(
            """{"type":"response.output_item.added","output_index":0,"sequence_number":1,
                "item":{"type":"function_call","id":"fc_1","call_id":"call_1","name":"get_weather",
                "arguments":"{}","status":"in_progress"}}"""
        )

        assertIs<OpenAIResponsesFunctionCall>(event.item)
        val toolCall = assertNotNull(event.toolCall)
        assertEquals("function_call", toolCall.type)
        assertEquals("fc_1", toolCall.itemId)
        assertEquals("call_1", toolCall.callId)
        assertEquals("get_weather", toolCall.name)
        assertEquals("{}", toolCall.arguments)
        assertEquals("in_progress", toolCall.status)
    }

    @Test
    fun testOutputItemDoneWebSearchCall() {
        val event = decode(
            """{"type":"response.output_item.done","output_index":1,"sequence_number":4,
                "item":{"type":"web_search_call","id":"ws_1","status":"completed"}}"""
        )

        assertIs<OpenAIResponsesWebSearchCall>(event.item)
        assertEquals("web_search_call", event.toolCall?.type)
        assertEquals("ws_1", event.toolCall?.itemId)
        assertEquals("completed", event.toolCall?.status)
    }

    @Test
    fun testOutputItemAddedMessageHasNoToolCall() {
        val event = decode(
            """{"type":"response.output_item.added","output_index":0,"sequence_number":1,
                "item":{"type":"message","id":"msg_1","role":"assistant",
                "content":[{"type":"output_text","text":"Hi"}],"status":"in_progress"}}"""
        )

        assertNull(event.toolCall)
        assertNotNull(event.item)
    }

    @Test
    fun testOutputItemAddedMessageWithoutStatus() {
        // Real streams may omit `status` for a freshly added message item.
        val event = decode(
            """{"type":"response.output_item.added","output_index":0,"sequence_number":2,
                "item":{"type":"message","id":"msg_1","role":"assistant","content":[]}}"""
        )

        val message = assertIs<OpenAIResponsesOutputMessage>(event.item)
        assertNull(message.status)
        assertNull(event.toolCall)
    }

    @Test
    fun testOutputItemAddedToolCallsWithoutStatus() {
        val webSearch = decode(
            """{"type":"response.output_item.added","output_index":0,"sequence_number":2,
                "item":{"type":"web_search_call","id":"ws_1"}}"""
        )
        assertEquals("web_search_call", webSearch.toolCall?.type)
        assertNull(webSearch.toolCall?.status)

        val fileSearch = decode(
            """{"type":"response.output_item.added","output_index":0,"sequence_number":3,
                "item":{"type":"file_search_call","id":"fs_1"}}"""
        )
        assertEquals("file_search_call", fileSearch.toolCall?.type)
        assertNull(fileSearch.toolCall?.status)
    }

    /* ====================== tool status events ====================== */

    @Test
    fun testWebSearchCallCompleted() {
        val event = decode(
            """{"type":"response.web_search_call.completed","item_id":"ws_1","output_index":0,"sequence_number":2}"""
        )

        assertEquals("web_search_call", event.toolCall?.type)
        assertEquals("ws_1", event.toolCall?.itemId)
        assertNull(event.text)
    }

    @Test
    fun testFileSearchCallSearching() {
        val event = decode(
            """{"type":"response.file_search_call.searching","item_id":"fs_1","output_index":0,"sequence_number":1}"""
        )

        assertEquals("file_search_call", event.toolCall?.type)
    }

    @Test
    fun testImageGenPartialImage() {
        val event = decode(
            """{"type":"response.image_generation_call.partial_image","item_id":"ig_1","output_index":0,
                "partial_image_b64":"abc","partial_image_index":0,"sequence_number":1,
                "size":"1024x1024","quality":"high","output_format":"png","background":"opaque"}"""
        )

        val partial = assertIs<OpenAIResponseStreamEvent.ImageGenCallPartialImage>(event)
        assertEquals("abc", partial.partialImageB64)
        assertEquals(0, partial.partialImageIndex)
        assertEquals("1024x1024", partial.size)
        assertEquals("high", partial.quality)
        assertEquals("png", partial.outputFormat)
        assertEquals("opaque", partial.background)
        assertEquals("image_generation_call", event.toolCall.type)
    }

    @Test
    fun testCompactionCompacting() {
        val event = decode(
            """{"type":"response.compaction.compacting","item_id":"cmp_1","output_index":0,"sequence_number":1}"""
        )

        assertIs<OpenAIResponseStreamEvent.CompactionCompacting>(event)
        assertNull(event.toolCall)
    }

    /* ====================== audio ====================== */

    @Test
    fun testAudioEvents() {
        val delta = decode("""{"type":"response.audio.delta","delta":"base64","sequence_number":1}""")
        assertEquals("base64", delta.text)

        val transcript = decode("""{"type":"response.audio.transcript.delta","delta":"Hi","sequence_number":2}""")
        assertEquals("Hi", transcript.text)

        val done = decode("""{"type":"response.audio.done","sequence_number":3}""")
        assertNull(done.text)
    }

    /* ====================== error ====================== */

    @Test
    fun testErrorEvent() {
        val event = decode(
            """{"type":"error","code":"ERR_SOMETHING","message":"Something went wrong","param":null,
                "sequence_number":9}"""
        )

        val error = assertIs<OpenAIResponseStreamEvent.Error>(event)
        assertEquals("ERR_SOMETHING", error.code)
        assertEquals("Something went wrong", error.message)
        assertNull(error.param)
        assertTrue(event.isTerminal)
    }

    /* ====================== serialization ====================== */

    @Test
    fun testSerializationRoundTrip() {
        val event: OpenAIResponseStreamEvent = OpenAIResponseStreamEvent.OutputTextDelta(
            contentIndex = 0,
            itemId = "msg_1",
            outputIndex = 0,
            delta = "Hi",
            sequenceNumber = 1,
        )

        val encoded = json.encodeToString(OpenAIResponseStreamEvent.serializer(), event)
        assertTrue(encoded.contains("\"type\":\"response.output_text.delta\""))

        val decoded = decode(encoded)
        val delta = assertIs<OpenAIResponseStreamEvent.OutputTextDelta>(decoded)
        assertEquals("Hi", delta.delta)
        assertEquals("Hi", decoded.text)
    }

    @Test
    fun testSerializationRoundTripWithNestedSealedTypes() {
        val events: List<OpenAIResponseStreamEvent> = listOf(
            OpenAIResponseStreamEvent.ReasoningSummaryPartAdded(
                itemId = "rs_1",
                outputIndex = 0,
                part = OpenAIResponseOutputContent.SummaryText("summary"),
                summaryIndex = 0,
                sequenceNumber = 1,
            ),
            OpenAIResponseStreamEvent.ShellCallOutputContentDone(
                commandIndex = 0,
                itemId = "sh_1",
                outputIndex = 0,
                output = listOf(
                    OpenAIResponseShellCallOutput(
                        outcome = OpenAIResponseShellCallOutcome.Exit(0),
                        stdout = "ok",
                    ),
                ),
                sequenceNumber = 2,
            ),
            OpenAIResponseStreamEvent.OutputItemAdded(
                item = OpenAIResponsesFunctionCall(
                    id = "fc_1",
                    callId = "call_1",
                    name = "get_weather",
                    arguments = "{}",
                    status = null,
                ),
                outputIndex = 0,
                sequenceNumber = 3,
            ),
            OpenAIResponseStreamEvent.Error(
                code = "ERR",
                message = "boom",
                sequenceNumber = 4,
            ),
        )

        for (event in events) {
            val encoded = json.encodeToString(OpenAIResponseStreamEvent.serializer(), event)
            assertTrue(encoded.contains("\"type\":\"${event.type}\""), "missing discriminator for ${event.type}")
            val decoded = decode(encoded)
            assertEquals(event.type, decoded.type)
            assertEquals(event.sequenceNumber, decoded.sequenceNumber)
        }
    }

    @Test
    fun testUnknownTypeThrows() {
        val exception = runCatching {
            decode("""{"type":"response.unknown","sequence_number":1}""")
        }.exceptionOrNull()

        assertIs<SerializationException>(exception)
    }
}
