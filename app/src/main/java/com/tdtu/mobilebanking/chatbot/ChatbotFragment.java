package com.tdtu.mobilebanking.chatbot;

import android.util.Log;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.common.util.concurrent.ListenableFuture;
import com.google.firebase.vertexai.FirebaseVertexAI;
import com.google.firebase.vertexai.GenerativeModel;
import com.google.firebase.vertexai.java.GenerativeModelFutures;
import com.google.firebase.vertexai.type.Content;
import com.google.firebase.vertexai.type.GenerateContentResponse;
import com.tdtu.mobilebanking.BuildConfig;
import com.tdtu.mobilebanking.R;
import com.tdtu.mobilebanking.common.DateUtils;
import com.tdtu.mobilebanking.common.DeepLinkRouter;
import com.tdtu.mobilebanking.common.ui.ScreenHeader;
import com.tdtu.mobilebanking.databinding.FragmentChatbotBinding;
import com.tdtu.mobilebanking.databinding.ItemChatMessageBinding;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * C6 - Chatbot AI hỗ trợ khách hàng & điều hướng qua DeepLinkRouter:
 * pay_phone, pay_bills, history, transfer, branches.
 */
public class ChatbotFragment extends Fragment {

    private static final String TAG = "CHATBOT";

    private static final String SYSTEM_PROMPT =
            "Bạn là trợ lý ảo của ứng dụng ngân hàng SHA Bank. Trả lời bằng tiếng Việt, ngắn gọn, thân thiện. "
                    + "CHỈ trả về JSON hợp lệ dạng {\"reply\":\"...\",\"route\":\"...\"}. "
                    + "route phải là một trong các giá trị: pay_phone, pay_bills, history, transfer, branches, none. "
                    + "Nếu câu hỏi không liên quan ngân hàng, vẫn trả lời lịch sự với route none. "
                    + "Không bao giờ tự thực hiện giao dịch; chỉ giải đáp và gắn route phù hợp để khách tự bấm mở.";

    private FragmentChatbotBinding b;
    private ChatAdapter adapter;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        b = FragmentChatbotBinding.inflate(inflater, container, false);
        return b.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        ScreenHeader.bind(this, b.header, R.string.bot_title);
        adapter = new ChatAdapter(this::openRoute);
        b.recycler.setLayoutManager(new LinearLayoutManager(requireContext()));
        b.recycler.setAdapter(adapter);

        addBotMessage("Xin chào! Tôi có thể hỗ trợ bạn kiểm tra lịch sử giao dịch, chuyển tiền, "
                + "đóng hóa đơn điện nước, nạp điện thoại hoặc tìm chi nhánh gần nhất.", "none");

        b.btnSend.setOnClickListener(v -> sendCurrentInput());
        b.chipHistory.setOnClickListener(v -> sendText("Xem lịch sử giao dịch tháng này"));
        b.chipBills.setOnClickListener(v -> sendText("Tôi muốn đóng tiền điện"));
        b.chipBranches.setOnClickListener(v -> sendText("Tìm chi nhánh gần đây"));
    }

    private void sendCurrentInput() {
        String text = b.etMessage.getText() == null ? "" : b.etMessage.getText().toString().trim();
        if (text.isEmpty()) return;
        b.etMessage.setText("");
        sendText(text);
    }

    private void sendText(String userMessage) {
        adapter.add(new ChatMsg(true, userMessage, "none"));
        scrollToBottom();
        b.progress.setVisibility(View.VISIBLE);
        b.btnSend.setEnabled(false);

        if (!BuildConfig.GEMINI_API_KEY.trim().isEmpty()) {
            askGeminiRestApi(userMessage);
        } else {
            askFirebaseVertexAi(userMessage);
        }
    }

    private void askFirebaseVertexAi(String userMessage) {
        try {
            GenerativeModel gm = FirebaseVertexAI.getInstance().generativeModel(FALLBACK_MODELS[0]);
            GenerativeModelFutures model = GenerativeModelFutures.from(gm);
            Content prompt = new Content.Builder()
                    .addText(SYSTEM_PROMPT + "\nNgười dùng: " + userMessage)
                    .build();

            ListenableFuture<GenerateContentResponse> future = model.generateContent(prompt);
            future.addListener(() -> {
                if (b == null) return;
                try {
                    GenerateContentResponse res = future.get();
                    String text = res != null ? res.getText() : null;
                    if (text != null && !text.trim().isEmpty()) {
                        finishBotResponse(text);
                    } else {
                        fallbackLocalAssistant(userMessage);
                    }
                } catch (Exception e) {
                    fallbackLocalAssistant(userMessage);
                }
            }, ContextCompat.getMainExecutor(requireContext()));
        } catch (Exception e) {
            fallbackLocalAssistant(userMessage);
        }
    }

    /** Model dự phòng khi không liệt kê được model từ API. Alias "-latest" luôn trỏ tới bản Flash hiện hành. */
    private static final String[] FALLBACK_MODELS = {
            "gemini-flash-latest", "gemini-flash-lite-latest", "gemini-2.5-flash", "gemini-2.5-flash-lite"};
    private static final String API = "https://generativelanguage.googleapis.com/v1beta/";
    /** Model hỏi được lần gần nhất: lần sau thử nó trước cho nhanh. */
    @Nullable private static volatile String lastGoodModel;
    @Nullable private static volatile List<String> discoveredModels;

    /**
     * Thứ tự model thử: model chạy được lần trước, gemini.model trong local.properties,
     * các model "flash" mà key này được dùng (hỏi API ListModels), rồi danh sách dự phòng.
     * Google ngừng model cũ khá nhanh (trả 404), nên không cố định tên model trong code.
     */
    private static List<String> geminiModels(String key) {
        List<String> out = new ArrayList<>();
        addUnique(out, lastGoodModel);
        addUnique(out, BuildConfig.GEMINI_MODEL.trim());
        if (discoveredModels == null && key != null) discoveredModels = listFlashModels(key);
        if (discoveredModels != null) for (String m : discoveredModels) addUnique(out, m);
        for (String m : FALLBACK_MODELS) addUnique(out, m);
        return out;
    }

    private static void addUnique(List<String> list, @Nullable String m) {
        if (m != null && !m.isEmpty() && !list.contains(m)) list.add(m);
    }

    /** GET models: lấy các model Flash hỗ trợ generateContent (bỏ bản image/tts/audio/live). */
    @Nullable
    private static List<String> listFlashModels(String key) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(API + "models?pageSize=200").openConnection();
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(10000);
            conn.setRequestProperty("x-goog-api-key", key);
            if (conn.getResponseCode() != 200) {
                Log.w(TAG, "ListModels HTTP " + conn.getResponseCode() + ": " + readBody(conn));
                return null;
            }
            JSONArray models = new JSONObject(readBody(conn)).optJSONArray("models");
            List<String> stable = new ArrayList<>();
            List<String> preview = new ArrayList<>();
            if (models == null) return stable;
            for (int i = 0; i < models.length(); i++) {
                JSONObject m = models.getJSONObject(i);
                String name = m.optString("name", "").replace("models/", "");
                String methods = String.valueOf(m.optJSONArray("supportedGenerationMethods"));
                if (!name.contains("flash") || !methods.contains("generateContent")) continue;
                if (name.matches(".*(image|tts|audio|live|embedding|vision|thinking-exp).*")) continue;
                (name.contains("preview") || name.contains("exp") ? preview : stable).add(name);
            }
            // Bản mới hơn đứng trước (tên model tăng dần theo phiên bản)
            stable.sort((x, y) -> y.compareTo(x));
            preview.sort((x, y) -> y.compareTo(x));
            stable.addAll(preview);
            Log.d(TAG, "Model khả dụng: " + stable);
            return stable;
        } catch (Exception e) {
            Log.w(TAG, "Không liệt kê được model Gemini", e);
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static String readBody(HttpURLConnection conn) {
        try {
            java.io.InputStream in = conn.getResponseCode() >= 400 ? conn.getErrorStream() : conn.getInputStream();
            if (in == null) return "";
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            return sb.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private void askGeminiRestApi(String userMessage) {
        final String key = BuildConfig.GEMINI_API_KEY.trim();
        io.execute(() -> {
            String text = null;
            try {
                JSONObject body = new JSONObject()
                        .put("systemInstruction", new JSONObject().put("parts",
                                new JSONArray().put(new JSONObject().put("text", SYSTEM_PROMPT))))
                        .put("contents", new JSONArray().put(new JSONObject()
                                .put("role", "user")
                                .put("parts", new JSONArray().put(new JSONObject().put("text", userMessage)))))
                        .put("generationConfig", new JSONObject()
                                .put("temperature", 0.4)
                                .put("responseMimeType", "application/json"));
                byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
                for (String model : geminiModels(key)) {
                    HttpURLConnection conn = null;
                    try {
                        conn = (HttpURLConnection) new URL(API + "models/" + model + ":generateContent").openConnection();
                        conn.setRequestMethod("POST");
                        conn.setConnectTimeout(8000);
                        conn.setReadTimeout(25000);
                        conn.setDoOutput(true);
                        conn.setRequestProperty("Content-Type", "application/json");
                        // Header thay cho ?key=: dùng được cho cả key AIza... lẫn key AQ. mới
                        conn.setRequestProperty("x-goog-api-key", key);
                        try (OutputStream os = conn.getOutputStream()) {
                            os.write(payload);
                        }
                        int code = conn.getResponseCode();
                        if (code != 200) {
                            Log.w(TAG, "Gemini " + model + " HTTP " + code + ": " + readBody(conn));
                            // 400/401/403: key sai hoặc bị chặn -> đổi model cũng không giúp được
                            if (code == 400 || code == 401 || code == 403) break;
                            continue; // 404 model bị ngừng, 429 hết quota, 5xx quá tải -> thử model khác
                        }
                        text = extractText(new JSONObject(readBody(conn)));
                        if (text == null || text.trim().isEmpty()) continue;
                        lastGoodModel = model;
                        Log.d(TAG, "Gemini trả lời bằng model " + model);
                        break;
                    } catch (java.io.IOException e) {
                        Log.w(TAG, "Gemini " + model + " lỗi mạng: " + e.getMessage());
                    } finally {
                        if (conn != null) conn.disconnect();
                    }
                }
            } catch (Exception e) {
                Log.w(TAG, "Gọi Gemini thất bại", e);
            }
            final String reply = text;
            mainHandler.post(() -> {
                if (b == null) return;
                if (reply == null || reply.trim().isEmpty()) fallbackLocalAssistant(userMessage);
                else finishBotResponse(reply);
            });
        });
    }

    /** Ghép mọi phần text (bỏ phần "thought" của model có suy luận). */
    @Nullable
    private static String extractText(JSONObject res) {
        JSONArray cands = res.optJSONArray("candidates");
        if (cands == null || cands.length() == 0) return null;
        JSONObject content = cands.optJSONObject(0) == null ? null : cands.optJSONObject(0).optJSONObject("content");
        JSONArray parts = content == null ? null : content.optJSONArray("parts");
        if (parts == null) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length(); i++) {
            JSONObject part = parts.optJSONObject(i);
            if (part == null || part.optBoolean("thought", false)) continue;
            sb.append(part.optString("text", ""));
        }
        return sb.toString();
    }

    private void finishBotResponse(String raw) {
        b.progress.setVisibility(View.GONE);
        b.btnSend.setEnabled(true);
        String cleaned = raw.replace("```json", "").replace("```", "").trim();
        try {
            JSONObject json = new JSONObject(cleaned);
            String reply = json.optString("reply", cleaned);
            String route = json.optString("route", "none");
            addBotMessage(reply, route);
        } catch (JSONException e) {
            addBotMessage(cleaned, "none");
        }
    }

    /** Hỗ trợ phân tích ý định cục bộ khi Gemini/Vertex AI chưa kích hoạt trên project Spark. */
    private void fallbackLocalAssistant(String input) {
        if (b == null) return;
        b.progress.setVisibility(View.GONE);
        b.btnSend.setEnabled(true);

        String lower = input.toLowerCase(Locale.ROOT);
        if (lower.contains("điện") && (lower.contains("thoại") || lower.contains("nạp") || lower.contains("card"))) {
            addBotMessage("Bạn có thể nạp tiền điện thoại Viettel, MobiFone, VinaPhone tại mục Nạp ĐT.", DeepLinkRouter.PAY_PHONE);
        } else if (lower.contains("hóa đơn") || lower.contains("tiền điện") || lower.contains("tiền nước")) {
            addBotMessage("Bạn có thể tra cứu mã khách hàng và thanh toán hóa đơn điện/nước tại đây.", DeepLinkRouter.PAY_BILLS);
        } else if (lower.contains("lịch sử") || lower.contains("giao dịch") || lower.contains("sao kê")) {
            addBotMessage("Tôi đã mở sẵn lối tắt xem lịch sử giao dịch tháng này cho bạn.", DeepLinkRouter.HISTORY);
        } else if (lower.contains("chuyển") || lower.contains("gửi tiền")) {
            addBotMessage("Bạn có thể chuyển khoản nội bộ bằng cách nhập số tài khoản người nhận.", DeepLinkRouter.TRANSFER);
        } else if (lower.contains("chi nhánh") || lower.contains("bản đồ") || lower.contains("gần")) {
            addBotMessage("Bấm bên dưới để xem bản đồ và tìm đường đi bộ tới chi nhánh gần nhất.", DeepLinkRouter.BRANCHES);
        } else {
            addBotMessage("Hiện dịch vụ Gemini AI trực tuyến chưa được bật trên gói Spark. "
                    + "Bạn vẫn có thể hỏi về: nạp ĐT, hóa đơn, lịch sử giao dịch, chuyển tiền, chi nhánh.", "none");
        }
    }

    private void addBotMessage(String text, String route) {
        adapter.add(new ChatMsg(false, text, route));
        scrollToBottom();
    }

    private void scrollToBottom() {
        int count = adapter.getItemCount();
        if (count > 0) b.recycler.smoothScrollToPosition(count - 1);
    }

    private void openRoute(String route) {
        String target = DeepLinkRouter.HISTORY.equals(route)
                ? DeepLinkRouter.history(DateUtils.monthKey(System.currentTimeMillis()), null)
                : route;
        boolean ok = DeepLinkRouter.navigate(NavHostFragment.findNavController(this), target);
        if (!ok) {
            Toast.makeText(requireContext(), R.string.common_feature_not_ready, Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        b = null;
    }

    interface OnRouteClick {
        void onClick(String route);
    }

    static final class ChatMsg {
        final boolean isUser;
        final String text;
        final String route;

        ChatMsg(boolean isUser, String text, String route) {
            this.isUser = isUser;
            this.text = text;
            this.route = route;
        }
    }

    static final class ChatAdapter extends RecyclerView.Adapter<ChatAdapter.VH> {
        private final List<ChatMsg> items = new ArrayList<>();
        private final OnRouteClick onRouteClick;

        ChatAdapter(OnRouteClick onRouteClick) {
            this.onRouteClick = onRouteClick;
        }

        void add(ChatMsg msg) {
            items.add(msg);
            notifyItemInserted(items.size() - 1);
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemChatMessageBinding.inflate(
                    LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            ChatMsg m = items.get(position);
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) h.b.cardBubble.getLayoutParams();
            lp.gravity = m.isUser ? Gravity.END : Gravity.START;
            h.b.cardBubble.setLayoutParams(lp);
            h.b.cardBubble.setCardBackgroundColor(ContextCompat.getColor(
                    h.itemView.getContext(),
                    m.isUser ? R.color.brand_primary : R.color.surface));
            h.b.tvMessage.setTextColor(ContextCompat.getColor(
                    h.itemView.getContext(),
                    m.isUser ? R.color.white : R.color.on_surface));
            h.b.tvMessage.setText(m.text);

            boolean showRoute = !m.isUser && m.route != null && !m.route.isEmpty() && !"none".equals(m.route);
            h.b.btnOpenRoute.setVisibility(showRoute ? View.VISIBLE : View.GONE);
            h.b.btnOpenRoute.setOnClickListener(v -> onRouteClick.onClick(m.route));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        static final class VH extends RecyclerView.ViewHolder {
            final ItemChatMessageBinding b;

            VH(ItemChatMessageBinding b) {
                super(b.getRoot());
                this.b = b;
            }
        }
    }
}
