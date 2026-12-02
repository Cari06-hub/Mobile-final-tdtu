package com.tdtu.mobilebanking.chatbot;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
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

    private static final String TAG = "BOT";
    private static final String VERTEX_MODEL = "gemini-2.5-flash";
    private static final String[] GEMINI_REST_MODELS = {
            "gemini-2.5-flash",
            "gemini-3.5-flash-lite",
            "gemini-3-flash-preview"
    };

    private static final String SYSTEM_PROMPT =
            "Bạn là trợ lý ảo của ứng dụng ngân hàng TDTU Bank. Trả lời bằng tiếng Việt, ngắn gọn, thân thiện. "
                    + "CHỈ trả về JSON hợp lệ dạng {\"reply\":\"...\",\"route\":\"...\"}. "
                    + "route phải là một trong các giá trị: pay_phone, pay_bills, history, transfer, branches, none. "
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
            GenerativeModel gm = FirebaseVertexAI.getInstance().generativeModel(VERTEX_MODEL);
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
                    Log.w(TAG, "VertexAI failed: " + e.getMessage());
                    fallbackLocalAssistant(userMessage);
                }
            }, ContextCompat.getMainExecutor(requireContext()));
        } catch (Exception e) {
            Log.w(TAG, "VertexAI init failed: " + e.getMessage());
            fallbackLocalAssistant(userMessage);
        }
    }

    private void askGeminiRestApi(String userMessage) {
        String apiKey = BuildConfig.GEMINI_API_KEY.trim();
        io.execute(() -> {
            String replyText = null;
            for (String modelName : GEMINI_REST_MODELS) {
                RestResult result = requestGeminiModel(apiKey, modelName, userMessage);
                if (result.text != null && !result.text.trim().isEmpty()) {
                    replyText = result.text;
                    break;
                }
                if (result.authDenied) {
                    break;
                }
            }
            final String finalReply = replyText;
            mainHandler.post(() -> {
                if (b == null) return;
                if (finalReply == null || finalReply.trim().isEmpty()) {
                    fallbackLocalAssistant(userMessage);
                } else {
                    finishBotResponse(finalReply);
                }
            });
        });
    }

    private RestResult requestGeminiModel(String apiKey, String modelName, String userMessage) {
        HttpURLConnection conn = null;
        try {
            String urlStr = "https://generativelanguage.googleapis.com/v1beta/models/"
                    + modelName + ":generateContent?key=" + apiKey;
            conn = (HttpURLConnection) new URL(urlStr).openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(8000);
            conn.setReadTimeout(8000);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json");

            JSONObject part = new JSONObject().put("text", SYSTEM_PROMPT + "\nNgười dùng: " + userMessage);
            JSONObject content = new JSONObject().put("parts", new JSONArray().put(part));
            JSONObject payload = new JSONObject().put("contents", new JSONArray().put(content));

            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.toString().getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code != 200) {
                Log.w(TAG, "Gemini REST [" + modelName + "] HTTP " + code);
                return new RestResult(null, code == 401 || code == 403);
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader br = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = br.readLine()) != null) sb.append(line);
            }
            JSONObject root = new JSONObject(sb.toString());
            String text = root.getJSONArray("candidates")
                    .getJSONObject(0)
                    .getJSONObject("content")
                    .getJSONArray("parts")
                    .getJSONObject(0)
                    .optString("text", "");
            return new RestResult(text, false);
        } catch (Exception e) {
            Log.w(TAG, "Gemini REST [" + modelName + "] error: " + e.getMessage());
            return new RestResult(null, false);
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private void finishBotResponse(String raw) {
        b.progress.setVisibility(View.GONE);
        b.btnSend.setEnabled(true);
        BotResponse parsed = parseBotResponse(raw);
        addBotMessage(parsed.reply, parsed.route);
    }

    static BotResponse parseBotResponse(String raw) {
        String cleaned = raw == null ? "" : raw.replace("```json", "").replace("```", "").trim();
        try {
            JSONObject json = new JSONObject(cleaned);
            String reply = json.optString("reply", cleaned);
            String route = json.optString("route", "none");
            return new BotResponse(reply, route);
        } catch (JSONException e) {
            return new BotResponse(cleaned, "none");
        }
    }

    private static final class RestResult {
        final String text;
        final boolean authDenied;

        RestResult(String text, boolean authDenied) {
            this.text = text;
            this.authDenied = authDenied;
        }
    }

    static final class BotResponse {
        final String reply;
        final String route;

        BotResponse(String reply, String route) {
            this.reply = reply;
            this.route = route;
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
