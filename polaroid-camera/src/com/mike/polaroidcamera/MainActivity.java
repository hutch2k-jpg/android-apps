package com.mike.polaroidcamera;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.ImageFormat;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SurfaceTexture;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.camera2.CameraAccessException;
import android.hardware.camera2.CameraCaptureSession;
import android.hardware.camera2.CameraCharacteristics;
import android.hardware.camera2.CameraDevice;
import android.hardware.camera2.CameraManager;
import android.hardware.camera2.CaptureRequest;
import android.hardware.camera2.TotalCaptureResult;
import android.hardware.camera2.params.StreamConfigurationMap;
import android.media.Image;
import android.media.ImageReader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.Size;
import android.view.Gravity;
import android.view.Surface;
import android.view.TextureView;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Random;

public class MainActivity extends Activity {
    private static final int REQ_CAMERA = 101;
    private static final int REQ_STORAGE = 102;
    private static final String HELP_EMAIL = "hutch2k@gmail.com";
    private static final String APP_VERSION_LABEL = "Polaroid Camera 1.2";
    private static final String[] FILTERS = {
            "Classic Polaroid", "Faded 70s", "Sepia", "Black & White", "Vivid Retro", "Original"
    };
    // flash modes: 0 off, 1 auto, 2 on
    private static final String[] FLASH_LABELS = {"Flash: Off", "Flash: Auto", "Flash: On"};

    private final Handler ui = new Handler(Looper.getMainLooper());

    private TextureView preview;
    private TextView status;
    private TextView titleView;
    private Button shutterBtn;
    private Button switchBtn;
    private Button flashBtn;
    private EditText captionInput;
    private LinearLayout cameraLayout;
    private LinearLayout resultLayout;
    private LinearLayout permissionLayout;
    private ImageView resultView;
    private final List<Button> filterButtons = new ArrayList<>();
    private final List<Button> resultFilterButtons = new ArrayList<>();

    private CameraManager cameraManager;
    private CameraDevice cameraDevice;
    private CameraCaptureSession session;
    private ImageReader imageReader;
    private HandlerThread bgThread;
    private Handler bgHandler;
    private String cameraId;
    private boolean frontFacing = false;
    private boolean flashAvailable = false;
    private int flashMode = 0;
    private int sensorOrientation = 90;
    private Size previewSize = new Size(1280, 960);
    private Size captureSize = new Size(1920, 1440);
    private volatile boolean capturing = false;

    private int selectedFilter = 0;
    private Bitmap capturedPhoto;   // square, rotated, unfiltered
    private Bitmap polaroidPrint;   // composed framed print
    private Uri savedUri;
    private boolean pendingSaveAfterPermission = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cameraManager = (CameraManager) getSystemService(Context.CAMERA_SERVICE);
        buildUi();
        updateFilterButtons();
        if (hasCameraPermission()) {
            showCamera();
        } else {
            showPermission("Polaroid Camera needs camera permission to take photos. "
                    + "Nothing is uploaded — photos stay on your phone until you save or share them.");
        }
    }

    // ---------- UI ----------
    private GradientDrawable rounded(int color, float radius, int strokeColor, int strokeWidth) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(radius);
        if (strokeWidth > 0) d.setStroke(strokeWidth, strokeColor);
        return d;
    }

    private Button chunkyButton(String text, int bg, int fg, float textSize) {
        Button b = new Button(this);
        b.setText(text);
        b.setTextSize(textSize);
        b.setTextColor(fg);
        b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setBackground(rounded(bg, 28f, Color.rgb(43, 36, 32), 3));
        b.setPadding(28, 18, 28, 18);
        return b;
    }

    private TextView label(String text, float size, boolean bold, int color) {
        TextView t = new TextView(this);
        t.setText(text);
        t.setTextSize(size);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
    }

    private void buildUi() {
        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(Color.rgb(246, 239, 226)); // cream

        ScrollView scroll = new ScrollView(this);
        LinearLayout main = new LinearLayout(this);
        main.setOrientation(LinearLayout.VERTICAL);
        main.setPadding(36, 36, 36, 36);
        scroll.addView(main);
        root.addView(scroll, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // Title row with rainbow stripe accent
        titleView = label("Polaroid Camera", 30, true, Color.rgb(43, 36, 32));
        titleView.setGravity(Gravity.CENTER);
        main.addView(titleView, matchWrap());
        LinearLayout stripe = new LinearLayout(this);
        stripe.setOrientation(LinearLayout.HORIZONTAL);
        int[] stripeColors = {Color.rgb(230, 57, 70), Color.rgb(244, 132, 43),
                Color.rgb(250, 197, 66), Color.rgb(90, 170, 90), Color.rgb(60, 120, 200)};
        for (int c : stripeColors) {
            View v = new View(this);
            v.setBackgroundColor(c);
            stripe.addView(v, new LinearLayout.LayoutParams(0, 14, 1f));
        }
        LinearLayout.LayoutParams stripeLp = matchWrap();
        stripeLp.setMargins(60, 10, 60, 18);
        main.addView(stripe, stripeLp);

        // Status line with a Help button beside it, visible on every screen
        // (permission, camera and result) without pushing the controls down.
        LinearLayout statusRow = new LinearLayout(this);
        statusRow.setOrientation(LinearLayout.HORIZONTAL);
        statusRow.setGravity(Gravity.CENTER_VERTICAL);
        status = label("", 14, false, Color.rgb(90, 70, 60));
        status.setGravity(Gravity.CENTER);
        statusRow.addView(status, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        Button helpBtn = chunkyButton("Help", Color.rgb(255, 252, 245),
                Color.rgb(43, 36, 32), 15);
        helpBtn.setContentDescription("Help");
        helpBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { showHelpDialog(); }
        });
        LinearLayout.LayoutParams helpLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        helpLp.setMargins(12, 0, 0, 0);
        statusRow.addView(helpBtn, helpLp);
        main.addView(statusRow, matchWrap());

        // ---- Permission layout ----
        permissionLayout = new LinearLayout(this);
        permissionLayout.setOrientation(LinearLayout.VERTICAL);
        permissionLayout.setGravity(Gravity.CENTER);
        permissionLayout.setPadding(24, 48, 24, 48);
        TextView permText = label("", 17, false, Color.rgb(43, 36, 32));
        permText.setId(1001);
        permText.setGravity(Gravity.CENTER);
        permissionLayout.addView(permText, matchWrap());
        Button grantBtn = chunkyButton("Allow camera", Color.rgb(230, 57, 70), Color.WHITE, 18);
        grantBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { requestCameraPermission(); }
        });
        LinearLayout.LayoutParams grantLp = matchWrap();
        grantLp.setMargins(40, 36, 40, 0);
        permissionLayout.addView(grantBtn, grantLp);
        main.addView(permissionLayout, matchWrap());

        // ---- Camera layout ----
        cameraLayout = new LinearLayout(this);
        cameraLayout.setOrientation(LinearLayout.VERTICAL);

        // Viewfinder in a white instant-print style frame
        FrameLayout frame = new FrameLayout(this);
        frame.setBackground(rounded(Color.WHITE, 12f, Color.rgb(210, 200, 185), 2));
        frame.setPadding(28, 28, 28, 90);
        preview = new TextureView(this);
        preview.setSurfaceTextureListener(surfaceListener);
        // Square-ish viewfinder: height set from width in onLayout via aspect trick below
        frame.addView(preview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, 1050));
        cameraLayout.addView(frame, matchWrap());

        // Controls row: flash | shutter | switch
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.HORIZONTAL);
        controls.setGravity(Gravity.CENTER_VERTICAL);
        controls.setPadding(0, 28, 0, 8);

        flashBtn = chunkyButton(FLASH_LABELS[0], Color.rgb(255, 252, 245), Color.rgb(43, 36, 32), 14);
        flashBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                flashMode = (flashMode + 1) % 3;
                flashBtn.setText(FLASH_LABELS[flashMode]);
                restartPreview();
            }
        });
        controls.addView(flashBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        shutterBtn = new Button(this);
        shutterBtn.setText("●");
        shutterBtn.setTextSize(44);
        shutterBtn.setTextColor(Color.WHITE);
        GradientDrawable shutterBg = new GradientDrawable();
        shutterBg.setShape(GradientDrawable.OVAL);
        shutterBg.setColor(Color.rgb(230, 57, 70));
        shutterBg.setStroke(8, Color.rgb(43, 36, 32));
        shutterBtn.setBackground(shutterBg);
        shutterBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { takePhoto(); }
        });
        LinearLayout.LayoutParams shutterLp = new LinearLayout.LayoutParams(220, 220);
        shutterLp.setMargins(28, 0, 28, 0);
        controls.addView(shutterBtn, shutterLp);

        switchBtn = chunkyButton("Flip camera", Color.rgb(255, 252, 245), Color.rgb(43, 36, 32), 14);
        switchBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                frontFacing = !frontFacing;
                setStatus(frontFacing ? "Front camera" : "Back camera");
                closeCamera();
                openCamera();
            }
        });
        controls.addView(switchBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        cameraLayout.addView(controls, matchWrap());

        cameraLayout.addView(filterRow(filterButtons), matchWrap());
        main.addView(cameraLayout, matchWrap());

        // ---- Result layout ----
        resultLayout = new LinearLayout(this);
        resultLayout.setOrientation(LinearLayout.VERTICAL);
        resultLayout.setVisibility(View.GONE);

        resultView = new ImageView(this);
        resultView.setAdjustViewBounds(true);
        resultView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        resultLayout.addView(resultView, matchWrap());

        resultLayout.addView(filterRow(resultFilterButtons), matchWrap());

        captionInput = new EditText(this);
        captionInput.setHint("Write a caption on the print (optional)");
        captionInput.setTextSize(17);
        captionInput.setTextColor(Color.rgb(43, 36, 32));
        captionInput.setHintTextColor(Color.rgb(150, 135, 120));
        captionInput.setBackground(rounded(Color.WHITE, 18f, Color.rgb(210, 200, 185), 2));
        captionInput.setPadding(28, 22, 28, 22);
        captionInput.setSingleLine(true);
        captionInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (capturedPhoto != null) {
                    savedUri = null;
                    renderPrint();
                }
            }
        });
        LinearLayout.LayoutParams capLp = matchWrap();
        capLp.setMargins(0, 20, 0, 8);
        resultLayout.addView(captionInput, capLp);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setPadding(0, 16, 0, 0);
        Button saveBtn = chunkyButton("Save to gallery", Color.rgb(43, 36, 32), Color.WHITE, 16);
        saveBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { savePrint(false); }
        });
        Button shareBtn = chunkyButton("Share", Color.rgb(60, 120, 200), Color.WHITE, 16);
        shareBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { savePrint(true); }
        });
        Button retakeBtn = chunkyButton("Retake", Color.rgb(255, 252, 245), Color.rgb(43, 36, 32), 16);
        retakeBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { discardAndRetake(); }
        });
        LinearLayout.LayoutParams aLp = new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        aLp.setMargins(6, 0, 6, 0);
        actions.addView(saveBtn, aLp);
        actions.addView(shareBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        actions.addView(retakeBtn, new LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        resultLayout.addView(actions, matchWrap());
        main.addView(resultLayout, matchWrap());

        setContentView(root);
    }

    private View filterRow(final List<Button> into) {
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, 18, 0, 6);
        for (int i = 0; i < FILTERS.length; i++) {
            final int idx = i;
            Button b = chunkyButton(FILTERS[i], Color.rgb(255, 252, 245), Color.rgb(43, 36, 32), 14);
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    selectedFilter = idx;
                    updateFilterButtons();
                    if (capturedPhoto != null) {
                        savedUri = null;
                        renderPrint();
                    }
                }
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(6, 0, 6, 0);
            row.addView(b, lp);
            into.add(b);
        }
        hsv.addView(row);
        return hsv;
    }

    private void updateFilterButtons() {
        List<List<Button>> all = Arrays.asList(filterButtons, resultFilterButtons);
        for (List<Button> list : all) {
            for (int i = 0; i < list.size(); i++) {
                Button b = list.get(i);
                if (i == selectedFilter) {
                    b.setBackground(rounded(Color.rgb(43, 36, 32), 28f, Color.rgb(43, 36, 32), 3));
                    b.setTextColor(Color.WHITE);
                } else {
                    b.setBackground(rounded(Color.rgb(255, 252, 245), 28f, Color.rgb(43, 36, 32), 3));
                    b.setTextColor(Color.rgb(43, 36, 32));
                }
            }
        }
    }

    private void setStatus(final String msg) {
        ui.post(new Runnable() {
            @Override public void run() { if (status != null) status.setText(msg); }
        });
    }

    // ---------- Help ----------
    private void showHelpDialog() {
        String helpText =
                APP_VERSION_LABEL + "\n\n"
                + "How to use Polaroid Camera:\n"
                + "• Allow camera permission when asked — photos stay on your "
                + "phone until you save or share them.\n"
                + "• Pick a filter (Classic Polaroid, Faded 70s, Sepia, "
                + "Black & White, Vivid Retro or Original). You can change "
                + "it again after taking the photo.\n"
                + "• Tap the big red shutter button to take a photo.\n"
                + "• Tap \"Flip camera\" to switch between the front and "
                + "back cameras.\n"
                + "• Tap the flash button to cycle Flash: Off, Flash: Auto "
                + "and Flash: On (if your phone has no flash, it is disabled).\n"
                + "• After the shot, write a caption on the print if you "
                + "like — leave it blank and today's date is used instead.\n"
                + "• Tap \"Save to gallery\" to save the print to "
                + "Pictures/PolaroidCamera, \"Share\" to send it to another "
                + "app, or \"Retake\" to discard it and shoot again.\n\n"
                + "This app is donationware: free to use. If it helps you "
                + "and you'd like to support it, donations are welcome. "
                + "Get in touch at " + HELP_EMAIL;

        ScrollView helpScroll = new ScrollView(this);
        LinearLayout helpLayout = new LinearLayout(this);
        helpLayout.setOrientation(LinearLayout.VERTICAL);
        helpLayout.setPadding(48, 32, 48, 16);
        TextView helpView = label(helpText, 16, false, Color.rgb(43, 36, 32));
        helpLayout.addView(helpView, matchWrap());
        Button emailBtn = chunkyButton("Email " + HELP_EMAIL,
                Color.rgb(60, 120, 200), Color.WHITE, 16);
        emailBtn.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openHelpEmail(); }
        });
        LinearLayout.LayoutParams emailLp = matchWrap();
        emailLp.setMargins(0, 28, 0, 8);
        helpLayout.addView(emailBtn, emailLp);
        helpScroll.addView(helpLayout);

        new AlertDialog.Builder(this)
                .setTitle("Help — " + APP_VERSION_LABEL)
                .setView(helpScroll)
                .setPositiveButton("Close", null)
                .show();
    }

    private void openHelpEmail() {
        String subject = "Polaroid Camera — help / donation";
        Intent intent = new Intent(Intent.ACTION_SENDTO);
        intent.setData(Uri.parse("mailto:" + HELP_EMAIL
                + "?subject=" + Uri.encode(subject)));
        intent.putExtra(Intent.EXTRA_SUBJECT, subject);
        try {
            startActivity(intent);
        } catch (ActivityNotFoundException e) {
            Toast.makeText(this,
                    "No email app found. You can write to " + HELP_EMAIL,
                    Toast.LENGTH_LONG).show();
            setStatus("No email app found. You can write to " + HELP_EMAIL);
        } catch (Exception e) {
            Toast.makeText(this,
                    "Couldn't open an email app. You can write to " + HELP_EMAIL,
                    Toast.LENGTH_LONG).show();
            setStatus("Couldn't open an email app. You can write to " + HELP_EMAIL);
        }
    }

    private void showPermission(String msg) {
        permissionLayout.setVisibility(View.VISIBLE);
        cameraLayout.setVisibility(View.GONE);
        resultLayout.setVisibility(View.GONE);
        TextView t = (TextView) permissionLayout.findViewById(1001);
        if (t != null) t.setText(msg);
    }

    private void showCamera() {
        permissionLayout.setVisibility(View.GONE);
        resultLayout.setVisibility(View.GONE);
        cameraLayout.setVisibility(View.VISIBLE);
    }

    // ---------- Permission ----------
    private boolean hasCameraPermission() {
        return checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED;
    }

    private void requestCameraPermission() {
        requestPermissions(new String[]{Manifest.permission.CAMERA}, REQ_CAMERA);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_CAMERA) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                showCamera();
                openCamera();
            } else {
                showPermission("Camera permission was denied, so Polaroid Camera can't take photos yet. "
                        + "Tap below to allow it — you can also enable it later in "
                        + "Settings > Apps > Polaroid Camera > Permissions.");
            }
        } else if (requestCode == REQ_STORAGE) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED
                    && pendingSaveAfterPermission) {
                pendingSaveAfterPermission = false;
                savePrint(false);
            } else {
                pendingSaveAfterPermission = false;
                setStatus("Storage permission denied — couldn't save to the gallery.");
            }
        }
    }

    // ---------- Lifecycle ----------
    @Override
    protected void onResume() {
        super.onResume();
        startBgThread();
        if (hasCameraPermission() && resultLayout.getVisibility() != View.VISIBLE) {
            showCamera();
            if (preview.isAvailable()) {
                openCamera();
            } else {
                preview.setSurfaceTextureListener(surfaceListener);
            }
        }
    }

    @Override
    protected void onPause() {
        closeCamera();
        stopBgThread();
        super.onPause();
    }

    private void startBgThread() {
        if (bgThread == null) {
            bgThread = new HandlerThread("polaroid-camera");
            bgThread.start();
            bgHandler = new Handler(bgThread.getLooper());
        }
    }

    private void stopBgThread() {
        if (bgThread != null) {
            bgThread.quitSafely();
            try { bgThread.join(500); } catch (InterruptedException ignored) {}
            bgThread = null;
            bgHandler = null;
        }
    }

    private final TextureView.SurfaceTextureListener surfaceListener =
            new TextureView.SurfaceTextureListener() {
        @Override
        public void onSurfaceTextureAvailable(SurfaceTexture surface, int width, int height) {
            if (hasCameraPermission() && resultLayout.getVisibility() != View.VISIBLE) openCamera();
        }
        @Override
        public void onSurfaceTextureSizeChanged(SurfaceTexture surface, int width, int height) {
            configureTransform(width, height);
        }
        @Override
        public boolean onSurfaceTextureDestroyed(SurfaceTexture surface) {
            closeCamera();
            return true;
        }
        @Override
        public void onSurfaceTextureUpdated(SurfaceTexture surface) {}
    };

    // ---------- Camera2 ----------
    private String pickCameraId(boolean front) {
        try {
            String fallback = null;
            for (String id : cameraManager.getCameraIdList()) {
                CameraCharacteristics c = cameraManager.getCameraCharacteristics(id);
                Integer facing = c.get(CameraCharacteristics.LENS_FACING);
                if (fallback == null) fallback = id;
                if (facing != null && ((front && facing == CameraCharacteristics.LENS_FACING_FRONT)
                        || (!front && facing == CameraCharacteristics.LENS_FACING_BACK))) {
                    return id;
                }
            }
            return fallback;
        } catch (Exception e) {
            return null;
        }
    }

    private Size chooseSize(Size[] sizes, int maxW, int maxH) {
        Size best = null;
        long bestArea = -1;
        if (sizes == null) return null;
        for (Size s : sizes) {
            if (s.getWidth() <= maxW && s.getHeight() <= maxH) {
                long area = (long) s.getWidth() * s.getHeight();
                if (area > bestArea) { bestArea = area; best = s; }
            }
        }
        if (best == null) {
            // smallest available as fallback
            for (Size s : sizes) {
                long area = (long) s.getWidth() * s.getHeight();
                if (best == null || area < bestArea || bestArea < 0) {
                    if (best == null || area < (long) best.getWidth() * best.getHeight()) best = s;
                }
                bestArea = area;
            }
        }
        return best;
    }

    private synchronized void openCamera() {
        if (!hasCameraPermission() || cameraDevice != null || !preview.isAvailable()) return;
        startBgThread();
        cameraId = pickCameraId(frontFacing);
        if (cameraId == null) {
            setStatus("No camera found on this device.");
            return;
        }
        try {
            CameraCharacteristics chars = cameraManager.getCameraCharacteristics(cameraId);
            Boolean flash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE);
            flashAvailable = flash != null && flash;
            Integer so = chars.get(CameraCharacteristics.SENSOR_ORIENTATION);
            sensorOrientation = so != null ? so : 90;
            StreamConfigurationMap map = chars.get(
                    CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP);
            if (map != null) {
                Size p = chooseSize(map.getOutputSizes(SurfaceTexture.class), 1280, 1280);
                if (p != null) previewSize = p;
                Size cap = chooseSize(map.getOutputSizes(ImageFormat.JPEG), 1920, 1920);
                if (cap != null) captureSize = cap;
            }
            ui.post(new Runnable() {
                @Override public void run() {
                    flashBtn.setEnabled(flashAvailable);
                    flashBtn.setAlpha(flashAvailable ? 1f : 0.4f);
                    if (!flashAvailable) flashBtn.setText("No flash");
                    else flashBtn.setText(FLASH_LABELS[flashMode]);
                }
            });
            if (imageReader != null) imageReader.close();
            imageReader = ImageReader.newInstance(captureSize.getWidth(), captureSize.getHeight(),
                    ImageFormat.JPEG, 2);
            imageReader.setOnImageAvailableListener(imageListener, bgHandler);
            configureTransform(preview.getWidth(), preview.getHeight());
            cameraManager.openCamera(cameraId, deviceCallback, bgHandler);
        } catch (CameraAccessException e) {
            setStatus("Couldn't open the camera: " + e.getMessage());
        } catch (SecurityException e) {
            showPermission("Camera permission is needed to take photos. Tap below to allow it.");
        } catch (Exception e) {
            setStatus("Camera error: " + e.getMessage());
        }
    }

    private final CameraDevice.StateCallback deviceCallback = new CameraDevice.StateCallback() {
        @Override
        public void onOpened(CameraDevice device) {
            cameraDevice = device;
            createSession();
        }
        @Override
        public void onDisconnected(CameraDevice device) {
            device.close();
            if (cameraDevice == device) cameraDevice = null;
            setStatus("Camera disconnected. Reopen the app or flip the camera.");
        }
        @Override
        public void onError(CameraDevice device, int error) {
            device.close();
            if (cameraDevice == device) cameraDevice = null;
            setStatus("Camera error (code " + error + "). Try flipping the camera or reopening the app.");
        }
    };

    private void createSession() {
        if (cameraDevice == null || !preview.isAvailable()) return;
        try {
            SurfaceTexture texture = preview.getSurfaceTexture();
            texture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            Surface previewSurface = new Surface(texture);
            List<Surface> surfaces = Arrays.asList(previewSurface, imageReader.getSurface());
            cameraDevice.createCaptureSession(surfaces,
                    new CameraCaptureSession.StateCallback() {
                @Override
                public void onConfigured(CameraCaptureSession s) {
                    session = s;
                    restartPreview();
                }
                @Override
                public void onConfigureFailed(CameraCaptureSession s) {
                    setStatus("Couldn't start the camera preview. Try flipping the camera.");
                }
            }, bgHandler);
        } catch (Exception e) {
            setStatus("Preview error: " + e.getMessage());
        }
    }

    private void applyFlashAndFocus(CaptureRequest.Builder builder) {
        builder.set(CaptureRequest.CONTROL_AF_MODE,
                CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE);
        if (!flashAvailable || flashMode == 0) {
            builder.set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON);
            builder.set(CaptureRequest.FLASH_MODE, CaptureRequest.FLASH_MODE_OFF);
        } else if (flashMode == 1) {
            builder.set(CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_ON_AUTO_FLASH);
        } else {
            builder.set(CaptureRequest.CONTROL_AE_MODE,
                    CaptureRequest.CONTROL_AE_MODE_ON_ALWAYS_FLASH);
        }
    }

    private void restartPreview() {
        if (cameraDevice == null || session == null || !preview.isAvailable()) return;
        try {
            SurfaceTexture texture = preview.getSurfaceTexture();
            texture.setDefaultBufferSize(previewSize.getWidth(), previewSize.getHeight());
            CaptureRequest.Builder builder =
                    cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW);
            builder.addTarget(new Surface(texture));
            applyFlashAndFocus(builder);
            session.setRepeatingRequest(builder.build(), null, bgHandler);
        } catch (Exception e) {
            setStatus("Preview error: " + e.getMessage());
        }
    }

    private synchronized void closeCamera() {
        try {
            if (session != null) { session.close(); session = null; }
        } catch (Exception ignored) {}
        try {
            if (cameraDevice != null) { cameraDevice.close(); cameraDevice = null; }
        } catch (Exception ignored) {}
        try {
            if (imageReader != null) { imageReader.close(); imageReader = null; }
        } catch (Exception ignored) {}
    }

    private void configureTransform(int viewWidth, int viewHeight) {
        if (preview == null || viewWidth == 0 || viewHeight == 0) return;
        Matrix matrix = new Matrix();
        RectF viewRect = new RectF(0, 0, viewWidth, viewHeight);
        float centerX = viewRect.centerX();
        float centerY = viewRect.centerY();
        // Preview buffer is landscape from the sensor; in portrait it is rotated 90/270.
        float bufferRatio = (float) previewSize.getHeight() / previewSize.getWidth();
        float viewRatio = (float) viewWidth / viewHeight;
        float scale;
        if (viewRatio > bufferRatio) {
            scale = viewRatio / bufferRatio;
            matrix.setScale(scale, 1f, centerX, centerY);
        } else {
            scale = bufferRatio / viewRatio;
            matrix.setScale(1f, scale, centerX, centerY);
        }
        preview.setTransform(matrix);
    }

    // ---------- Capture ----------
    private void takePhoto() {
        if (capturing) return;
        if (cameraDevice == null || session == null) {
            setStatus("Camera isn't ready yet — wait for the preview, then try again.");
            return;
        }
        capturing = true;
        setStatus("Capturing…");
        try {
            CaptureRequest.Builder builder =
                    cameraDevice.createCaptureRequest(CameraDevice.TEMPLATE_STILL_CAPTURE);
            builder.addTarget(imageReader.getSurface());
            applyFlashAndFocus(builder);
            // We rotate the bitmap ourselves; don't ask the HAL to rotate the JPEG.
            builder.set(CaptureRequest.JPEG_ORIENTATION, 0);
            session.capture(builder.build(),
                    new CameraCaptureSession.CaptureCallback() {
                @Override
                public void onCaptureCompleted(CameraCaptureSession s,
                        CaptureRequest request, TotalCaptureResult result) {
                    restartPreview();
                }
                @Override
                public void onCaptureFailed(CameraCaptureSession s, CaptureRequest request,
                        android.hardware.camera2.CaptureFailure failure) {
                    capturing = false;
                    setStatus("Capture failed (reason " + failure.getReason()
                            + "). Try again.");
                    restartPreview();
                }
            }, bgHandler);
        } catch (Exception e) {
            capturing = false;
            setStatus("Capture error: " + e.getMessage());
        }
    }

    private final ImageReader.OnImageAvailableListener imageListener =
            new ImageReader.OnImageAvailableListener() {
        @Override
        public void onImageAvailable(ImageReader reader) {
            Image image = null;
            try {
                image = reader.acquireLatestImage();
                if (image == null) return;
                ByteBuffer buffer = image.getPlanes()[0].getBuffer();
                byte[] bytes = new byte[buffer.remaining()];
                buffer.get(bytes);
                Bitmap raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.length);
                if (raw == null) {
                    setStatus("Couldn't decode the captured photo. Try again.");
                    capturing = false;
                    return;
                }
                Bitmap oriented = orientBitmap(raw);
                if (oriented != raw) raw.recycle();
                Bitmap square = centerSquare(oriented, 1200);
                if (square != oriented) oriented.recycle();
                capturedPhoto = square;
                savedUri = null;
                capturing = false;
                ui.post(new Runnable() {
                    @Override public void run() {
                        cameraLayout.setVisibility(View.GONE);
                        resultLayout.setVisibility(View.VISIBLE);
                        renderPrint();
                        setStatus("Here's your print — pick a filter, add a caption, then Save or Share.");
                    }
                });
            } catch (Exception e) {
                capturing = false;
                setStatus("Photo error: " + e.getMessage());
            } finally {
                if (image != null) image.close();
            }
        }
    };

    private Bitmap orientBitmap(Bitmap raw) {
        int rotation;
        if (frontFacing) {
            rotation = (sensorOrientation + 0) % 360;
        } else {
            rotation = (sensorOrientation - 0 + 360) % 360;
        }
        // If the HAL already returned a portrait image, don't rotate again.
        if (raw.getHeight() > raw.getWidth() && (rotation == 90 || rotation == 270)) {
            rotation = 0;
        }
        Matrix m = new Matrix();
        if (rotation != 0) m.postRotate(rotation);
        if (frontFacing) m.postScale(-1f, 1f); // mirror selfie to match preview
        if (rotation == 0 && !frontFacing) return raw;
        return Bitmap.createBitmap(raw, 0, 0, raw.getWidth(), raw.getHeight(), m, true);
    }

    private Bitmap centerSquare(Bitmap src, int maxDim) {
        int side = Math.min(src.getWidth(), src.getHeight());
        int x = (src.getWidth() - side) / 2;
        int y = (src.getHeight() - side) / 2;
        Bitmap cropped = Bitmap.createBitmap(src, x, y, side, side);
        if (side > maxDim) {
            Bitmap scaled = Bitmap.createScaledBitmap(cropped, maxDim, maxDim, true);
            if (scaled != cropped) cropped.recycle();
            return scaled;
        }
        return cropped;
    }

    // ---------- Filters & print composition ----------
    private ColorMatrix filterMatrix(int filter) {
        ColorMatrix cm = new ColorMatrix();
        switch (filter) {
            case 0: { // Classic Polaroid: warm, faded, lifted blacks
                ColorMatrix sat = new ColorMatrix();
                sat.setSaturation(0.85f);
                cm.postConcat(sat);
                float[] warm = {
                        0.98f, 0, 0, 0, 22,
                        0, 0.94f, 0, 0, 14,
                        0, 0, 0.84f, 0, 4,
                        0, 0, 0, 1, 0};
                cm.postConcat(new ColorMatrix(warm));
                break;
            }
            case 1: { // Faded 70s
                ColorMatrix sat = new ColorMatrix();
                sat.setSaturation(0.58f);
                cm.postConcat(sat);
                float[] faded = {
                        0.92f, 0.06f, 0, 0, 38,
                        0.04f, 0.86f, 0, 0, 26,
                        0, 0.04f, 0.70f, 0, 8,
                        0, 0, 0, 1, 0};
                cm.postConcat(new ColorMatrix(faded));
                break;
            }
            case 2: { // Sepia
                float[] sepia = {
                        0.393f, 0.769f, 0.189f, 0, 8,
                        0.349f, 0.686f, 0.168f, 0, 4,
                        0.272f, 0.534f, 0.131f, 0, 0,
                        0, 0, 0, 1, 0};
                cm.set(sepia);
                break;
            }
            case 3: { // Black & White
                cm.setSaturation(0f);
                float[] contrast = {
                        1.12f, 0, 0, 0, -14,
                        0, 1.12f, 0, 0, -14,
                        0, 0, 1.12f, 0, -14,
                        0, 0, 0, 1, 0};
                cm.postConcat(new ColorMatrix(contrast));
                break;
            }
            case 4: { // Vivid Retro
                ColorMatrix sat = new ColorMatrix();
                sat.setSaturation(1.45f);
                cm.postConcat(sat);
                float[] vivid = {
                        1.10f, 0, 0, 0, -8,
                        0, 1.04f, 0, 0, -4,
                        0, 0, 0.96f, 0, 2,
                        0, 0, 0, 1, 0};
                cm.postConcat(new ColorMatrix(vivid));
                break;
            }
            default: // Original
                break;
        }
        return cm;
    }

    private Bitmap applyFilter(Bitmap src, int filter) {
        int w = src.getWidth();
        int h = src.getHeight();
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(out);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        if (filter != 5) {
            paint.setColorFilter(new ColorMatrixColorFilter(filterMatrix(filter)));
        }
        canvas.drawBitmap(src, 0, 0, paint);

        if (filter == 5) return out;

        // Vignette
        float radius = Math.max(w, h) * 0.72f;
        RadialGradient gradient = new RadialGradient(w / 2f, h / 2f, radius,
                new int[]{Color.TRANSPARENT, Color.argb(105, 20, 10, 5)},
                new float[]{0.62f, 1f}, Shader.TileMode.CLAMP);
        Paint vig = new Paint();
        vig.setShader(gradient);
        canvas.drawRect(0, 0, w, h, vig);

        // Subtle grain (deterministic, sparse)
        Random random = new Random(12345L + filter);
        Paint grain = new Paint();
        int dots = (w * h) / 90;
        for (int i = 0; i < dots; i++) {
            int alpha = 8 + random.nextInt(20);
            grain.setColor(random.nextBoolean()
                    ? Color.argb(alpha, 255, 250, 240)
                    : Color.argb(alpha, 25, 18, 12));
            float gx = random.nextInt(w);
            float gy = random.nextInt(h);
            canvas.drawRect(gx, gy, gx + 2, gy + 2, grain);
        }
        return out;
    }

    private Bitmap composePolaroid(Bitmap photo, String caption) {
        int photoSize = photo.getWidth();
        int side = Math.round(photoSize * 0.065f);
        int top = side;
        int bottom = Math.round(photoSize * 0.24f);
        int margin = Math.round(photoSize * 0.035f); // room for shadow
        int width = photoSize + side * 2 + margin * 2;
        int height = photoSize + top + bottom + margin * 2;

        Bitmap print = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(print);
        canvas.drawColor(Color.rgb(232, 224, 210));

        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(Color.argb(70, 40, 30, 20));
        RectF shadowRect = new RectF(margin + 8, margin + 14,
                width - margin + 8, height - margin + 14);
        canvas.drawRoundRect(shadowRect, 10f, 10f, shadow);

        Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        framePaint.setColor(Color.rgb(255, 253, 245));
        RectF frameRect = new RectF(margin, margin, width - margin, height - margin);
        canvas.drawRoundRect(frameRect, 10f, 10f, framePaint);

        Paint outline = new Paint(Paint.ANTI_ALIAS_FLAG);
        outline.setStyle(Paint.Style.STROKE);
        outline.setStrokeWidth(2f);
        outline.setColor(Color.rgb(205, 195, 180));
        canvas.drawRoundRect(frameRect, 10f, 10f, outline);

        canvas.drawBitmap(photo, margin + side, margin + top, null);

        String text = caption != null ? caption.trim() : "";
        if (text.isEmpty()) {
            text = new SimpleDateFormat("MMM d, yyyy", Locale.US).format(new Date());
        }
        Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        textPaint.setColor(Color.rgb(70, 60, 55));
        textPaint.setTextAlign(Paint.Align.CENTER);
        try {
            textPaint.setTypeface(Typeface.create("cursive", Typeface.NORMAL));
        } catch (Exception ignored) {}
        float textSize = photoSize * 0.052f;
        textPaint.setTextSize(textSize);
        float maxWidth = width - margin * 2 - side * 2;
        while (textPaint.measureText(text) > maxWidth && textSize > 18f) {
            textSize -= 2f;
            textPaint.setTextSize(textSize);
        }
        float textY = margin + top + photoSize + bottom * 0.62f;
        canvas.drawText(text, width / 2f, textY, textPaint);
        return print;
    }

    private void renderPrint() {
        if (capturedPhoto == null) return;
        final int filter = selectedFilter;
        final String caption = captionInput.getText().toString();
        // Filtering a 1200px bitmap is quick, but keep it off the UI thread anyway.
        new Thread(new Runnable() {
            @Override public void run() {
                Bitmap filtered = applyFilter(capturedPhoto, filter);
                final Bitmap print = composePolaroid(filtered, caption);
                if (filtered != capturedPhoto) filtered.recycle();
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (polaroidPrint != null && polaroidPrint != print) {
                            polaroidPrint.recycle();
                        }
                        polaroidPrint = print;
                        resultView.setImageBitmap(print);
                    }
                });
            }
        }, "polaroid-render").start();
    }

    private void discardAndRetake() {
        capturedPhoto = null;
        savedUri = null;
        resultLayout.setVisibility(View.GONE);
        showCamera();
        setStatus("Ready — frame your shot and tap the red button.");
        if (preview.isAvailable()) openCamera();
    }

    // ---------- Save & share ----------
    private void savePrint(final boolean thenShare) {
        if (polaroidPrint == null) {
            setStatus("Take a photo first, then save or share it.");
            return;
        }
        if (savedUri != null) {
            if (thenShare) shareUri(savedUri);
            else setStatus("Already saved to Pictures/PolaroidCamera in your gallery.");
            return;
        }
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                        != PackageManager.PERMISSION_GRANTED) {
            pendingSaveAfterPermission = true;
            requestPermissions(new String[]{Manifest.permission.WRITE_EXTERNAL_STORAGE},
                    REQ_STORAGE);
            return;
        }
        final Bitmap print = polaroidPrint;
        setStatus("Saving…");
        new Thread(new Runnable() {
            @Override public void run() {
                Uri uri = null;
                String error = null;
                try {
                    uri = saveToGallery(print);
                } catch (Exception e) {
                    error = e.getMessage();
                }
                final Uri resultUri = uri;
                final String resultError = error;
                ui.post(new Runnable() {
                    @Override public void run() {
                        if (resultUri != null) {
                            savedUri = resultUri;
                            setStatus("Saved to Pictures/PolaroidCamera in your gallery.");
                            if (thenShare) shareUri(resultUri);
                        } else {
                            setStatus("Couldn't save to the gallery"
                                    + (resultError != null ? ": " + resultError : "."));
                        }
                    }
                });
            }
        }, "polaroid-save").start();
    }

    private Uri saveToGallery(Bitmap bitmap) throws Exception {
        String name = "Polaroid_" + new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US)
                .format(new Date()) + ".jpg";
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/PolaroidCamera");
            values.put(MediaStore.Images.Media.IS_PENDING, 1);
            Uri uri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new Exception("MediaStore returned no URI");
            OutputStream out = getContentResolver().openOutputStream(uri);
            if (out == null) throw new Exception("Couldn't open output stream");
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                    throw new Exception("JPEG compression failed");
                }
            } finally {
                out.close();
            }
            values.clear();
            values.put(MediaStore.Images.Media.IS_PENDING, 0);
            getContentResolver().update(uri, values, null, null);
            return uri;
        } else {
            File dir = new File(Environment.getExternalStoragePublicDirectory(
                    Environment.DIRECTORY_PICTURES), "PolaroidCamera");
            if (!dir.exists() && !dir.mkdirs()) {
                throw new Exception("Couldn't create Pictures/PolaroidCamera folder");
            }
            File file = new File(dir, name);
            FileOutputStream out = new FileOutputStream(file);
            try {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)) {
                    throw new Exception("JPEG compression failed");
                }
            } finally {
                out.close();
            }
            ContentValues values = new ContentValues();
            values.put(MediaStore.Images.Media.DATA, file.getAbsolutePath());
            values.put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg");
            values.put(MediaStore.Images.Media.DISPLAY_NAME, name);
            Uri uri = getContentResolver().insert(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) throw new Exception("Saved file but MediaStore insert failed");
            return uri;
        }
    }

    private void shareUri(Uri uri) {
        try {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("image/jpeg");
            intent.putExtra(Intent.EXTRA_STREAM, uri);
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(intent, "Share Polaroid print"));
        } catch (Exception e) {
            setStatus("Couldn't open sharing: " + e.getMessage()
                    + " — the print is saved in your gallery.");
        }
    }
}
