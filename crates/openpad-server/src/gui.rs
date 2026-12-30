#![cfg_attr(windows, windows_subsystem = "windows")]
//! LanPad PC server window: LAN auto-discovery, live PIN control, firewall helper, and player list.
use eframe::egui::{self, Color32, RichText, Vec2};
use openpad_protocol::{buttons, PadKind, State, DEFAULT_PORT, MAX_PLAYERS};
use openpad_server::{connect_url, local_ip, make_backend, server};
use std::net::UdpSocket;
use std::sync::{Arc, Mutex};

const MINT: Color32 = Color32::from_rgb(0x3D, 0xF2, 0xC0);
const MUTED: Color32 = Color32::from_rgb(0x8A, 0x90, 0xA0);
const WARN: Color32 = Color32::from_rgb(0xF5, 0xB8, 0x3D);
const DANGER: Color32 = Color32::from_rgb(0xE5, 0x48, 0x4D);

#[derive(Clone, Copy, PartialEq, Eq)]
enum Lang {
    Zh,
    En,
}

struct App {
    srv: Option<Arc<server::Server>>,
    error: Option<String>,
    ip: String,
    port: u16,
    pin_text: String,
    active_pin: u32,
    url: String,
    qr: Vec<bool>,
    qr_w: usize,
    show_qr: bool,
    test_slot: Option<usize>,
    test_large: u8,
    test_small: u8,
    fw_status: Arc<Mutex<Option<String>>>,
    dry: bool,
    lang: Lang,
}

impl App {
    fn new(pin: u32, dry: bool) -> App {
        let ip = local_ip();
        let port = DEFAULT_PORT;
        let mut app = App {
            srv: None,
            error: None,
            ip,
            port,
            pin_text: if pin == 0 { String::new() } else { pin.to_string() },
            active_pin: pin,
            url: String::new(),
            qr: vec![],
            qr_w: 0,
            show_qr: false,
            test_slot: None,
            test_large: 200,
            test_small: 150,
            fw_status: Arc::new(Mutex::new(None)),
            dry,
            lang: Lang::Zh,
        };
        app.start_server(pin);
        app
    }

    fn t<'a>(&self, zh: &'a str, en: &'a str) -> &'a str {
        match self.lang {
            Lang::Zh => zh,
            Lang::En => en,
        }
    }

    fn start_server(&mut self, pin: u32) {
        self.srv = None;
        self.error = None;
        self.active_pin = pin;
        let cfg = server::Config {
            name: std::env::var("COMPUTERNAME").unwrap_or_else(|_| "LanPad PC".into()),
            pin,
            max_players: MAX_PLAYERS,
            port: self.port,
        };
        self.url = connect_url(&self.ip, cfg.port, pin);
        self.qr.clear();
        self.qr_w = 0;
        if let Ok(c) = qrcode::QrCode::new(self.url.as_bytes()) {
            self.qr_w = c.width();
            self.qr = c.to_colors().into_iter().map(|c| c == qrcode::Color::Dark).collect();
        }
        let started = make_backend(self.dry).and_then(|b| {
            let sock = UdpSocket::bind(("0.0.0.0", cfg.port))
                .map_err(|e| format!("Cannot bind UDP port {}: {e}. Is another LanPad/OpenPad server running?", cfg.port))?;
            let srv = server::Server::new(sock, b, cfg);
            srv.spawn_reaper();
            let s = srv.clone();
            std::thread::spawn(move || s.run());
            Ok(srv)
        });
        match started {
            Ok(srv) => self.srv = Some(srv),
            Err(e) => self.error = Some(e),
        }
    }

    fn update_pin(&mut self, new_pin: u32) {
        self.active_pin = new_pin;
        self.url = connect_url(&self.ip, self.port, new_pin);
        self.qr.clear();
        self.qr_w = 0;
        if let Ok(c) = qrcode::QrCode::new(self.url.as_bytes()) {
            self.qr_w = c.width();
            self.qr = c.to_colors().into_iter().map(|c| c == qrcode::Color::Dark).collect();
        }
        if let Some(s) = &self.srv {
            s.set_pin(new_pin);
        } else {
            self.start_server(new_pin);
        }
    }

    #[cfg(windows)]
    fn add_firewall_rule(&mut self) {
        let port = self.port;
        let ok_msg = self.t(
            &format!("已加入 UDP {} 防火牆放行規則", port),
            &format!("Firewall rule added for UDP {}", port),
        ).to_string();
        let fail_msg = self.t("已取消權限或加入失敗。", "Firewall elevation cancelled or failed.").to_string();
        *self.fw_status.lock().unwrap() = Some(self.t("正在請求管理員權限…", "Requesting admin permission…").to_string());
        let fw_status = self.fw_status.clone();
        std::thread::spawn(move || {
            let cmd = format!(
                "netsh advfirewall firewall delete rule name=\"LanPad UDP\" >nul 2>&1 & netsh advfirewall firewall add rule name=\"LanPad UDP\" dir=in action=allow protocol=UDP localport={}",
                port
            );
            let status = std::process::Command::new("powershell")
                .args([
                    "-NoProfile",
                    "-Command",
                    &format!("Start-Process cmd -ArgumentList '/c {}' -Verb RunAs -Wait", cmd.replace('\'', "''")),
                ])
                .status();
            let msg = match status {
                Ok(s) if s.success() => ok_msg,
                _ => fail_msg,
            };
            *fw_status.lock().unwrap() = Some(msg);
        });
    }

    #[cfg(not(windows))]
    fn add_firewall_rule(&mut self) {
        *self.fw_status.lock().unwrap() = Some(format!("Allow inbound UDP {} in your firewall.", self.port));
    }
}

fn load_cjk_font(ctx: &egui::Context) {
    #[cfg(windows)]
    {
        for path in [
            r"C:\Windows\Fonts\msjh.ttc",
            r"C:\Windows\Fonts\msyh.ttc",
            r"C:\Windows\Fonts\simsun.ttc",
        ] {
            if let Ok(bytes) = std::fs::read(path) {
                let mut fonts = egui::FontDefinitions::default();
                fonts.font_data.insert("cjk".to_owned(), egui::FontData::from_owned(bytes).into());
                if let Some(fam) = fonts.families.get_mut(&egui::FontFamily::Proportional) {
                    fam.insert(0, "cjk".to_owned());
                }
                if let Some(fam) = fonts.families.get_mut(&egui::FontFamily::Monospace) {
                    fam.push("cjk".to_owned());
                }
                ctx.set_fonts(fonts);
                break;
            }
        }
    }
}

impl eframe::App for App {
    fn update(&mut self, ctx: &egui::Context, _: &mut eframe::Frame) {
        ctx.request_repaint_after(std::time::Duration::from_millis(400));
        let frame = egui::Frame::none().fill(Color32::from_rgb(0x0B, 0x0C, 0x0F)).inner_margin(24.0);
        egui::CentralPanel::default().frame(frame).show(ctx, |ui| {
            ui.horizontal(|ui| {
                ui.vertical(|ui| {
                    ui.label(RichText::new("LANPAD").size(28.0).strong().extra_letter_spacing(3.0));
                    ui.label(
                        RichText::new(self.t(
                            "電腦免安裝接收端 · 支援實體掌機與手機觸控",
                            "Portable PC Receiver · Physical Handhelds & Touch",
                        ))
                        .color(MUTED),
                    );
                });
                ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                    let lang_btn = match self.lang {
                        Lang::Zh => "EN / 中文",
                        Lang::En => "中文 / EN",
                    };
                    if ui.button(lang_btn).clicked() {
                        self.lang = if self.lang == Lang::Zh { Lang::En } else { Lang::Zh };
                    }
                    ui.add_space(8.0);
                    if self.srv.is_some() {
                        ui.label(RichText::new(self.t("● 運作中", "● ONLINE")).color(MINT).monospace().strong());
                    } else {
                        ui.label(RichText::new(self.t("● 錯誤", "● ERROR")).color(DANGER).monospace().strong());
                    }
                });
            });

            ui.add_space(12.0);
            if let Some(e) = &self.error {
                ui.label(RichText::new(e).color(DANGER));
                if ui.button(self.t("重試", "Retry")).clicked() {
                    let p = self.pin_text.trim().parse().unwrap_or(0);
                    self.start_server(p);
                }
                return;
            }

            egui::Frame::none()
                .fill(Color32::from_rgb(0x14, 0x16, 0x1B))
                .rounding(12.0)
                .stroke(egui::Stroke::new(1.0_f32, Color32::from_rgb(0x2C, 0x31, 0x3B)))
                .inner_margin(14.0)
                .show(ui, |ui| {
                    ui.horizontal(|ui| {
                        ui.vertical(|ui| {
                            ui.label(RichText::new(self.t("區網自動發現已啟用", "LAN AUTO-DISCOVERY ACTIVE")).color(MINT).small().strong());
                            ui.label(RichText::new(format!("IP: {}:{}", self.ip, self.port)).monospace());
                            ui.label(
                                RichText::new(self.t(
                                    "請在同一個 Wi-Fi 下打開 Odin / 手機端的 LanPad，即可自動看到這台電腦並點選連線。",
                                    "Open LanPad on your Odin / phone on the same Wi-Fi — it will appear automatically.",
                                ))
                                .color(MUTED)
                                .small(),
                            );
                        });
                    });
                    ui.add_space(8.0);
                    ui.horizontal(|ui| {
                        ui.label(RichText::new(self.t("PIN 碼 (選填):", "PIN (optional):")).color(MUTED));
                        let hint = self.t("無", "None");
                        let resp = ui.add(
                            egui::TextEdit::singleline(&mut self.pin_text)
                                .desired_width(80.0)
                                .hint_text(hint),
                        );
                        self.pin_text.retain(|c| c.is_ascii_digit());
                        if self.pin_text.len() > 8 {
                            self.pin_text.truncate(8);
                        }
                        if ui.button(self.t("套用 PIN", "Apply PIN")).clicked()
                            || (resp.lost_focus() && ui.input(|i| i.key_pressed(egui::Key::Enter)))
                        {
                            let new_pin = self.pin_text.trim().parse().unwrap_or(0);
                            if new_pin != self.active_pin {
                                self.update_pin(new_pin);
                            }
                        }
                        ui.separator();
                        if ui.button(self.t("放行 UDP 防火牆", "Allow UDP Firewall")).clicked() {
                            self.add_firewall_rule();
                        }
                        let qr_label = if self.show_qr {
                            self.t("隱藏 QR", "Hide QR")
                        } else {
                            self.t("顯示 QR", "Show QR")
                        };
                        if ui.button(qr_label).clicked() {
                            self.show_qr = !self.show_qr;
                        }
                        if ui.button(self.t("複製連結", "Copy Link")).clicked() {
                            ui.output_mut(|o| o.copied_text = self.url.clone());
                        }
                    });
                    if let Some(msg) = self.fw_status.lock().unwrap().as_ref() {
                        ui.add_space(4.0);
                        ui.label(RichText::new(msg).color(WARN).small());
                    }
                });

            if self.show_qr && self.qr_w > 0 {
                ui.add_space(10.0);
                let cell = 4.0;
                let n = self.qr_w + 6;
                let (rect, _) = ui.allocate_exact_size(Vec2::splat(n as f32 * cell), egui::Sense::hover());
                let p = ui.painter();
                p.rect_filled(rect, 8.0, Color32::WHITE);
                for (i, dark) in self.qr.iter().enumerate() {
                    if *dark {
                        let (x, y) = ((i % self.qr_w + 3) as f32, (i / self.qr_w + 3) as f32);
                        let r = egui::Rect::from_min_size(rect.min + Vec2::new(x, y) * cell, Vec2::splat(cell));
                        p.rect_filled(r, 0.0, Color32::BLACK);
                    }
                }
            }

            ui.add_space(16.0);
            ui.label(
                RichText::new(self.t("已連線的手柄", "CONNECTED CONTROLLERS"))
                    .small()
                    .color(MUTED)
                    .extra_letter_spacing(2.0),
            );
            ui.add_space(6.0);
            let players = self.srv.as_ref().map(|s| s.players()).unwrap_or_default();
            if players.is_empty() {
                ui.label(RichText::new(self.t("正在等待區網裝置連線…", "Waiting for devices on LAN…")).color(MUTED));
            }
            let disc_lbl = self.t("中斷連線", "Disconnect").to_string();
            let test_lbl = self.t("連線測試", "Test").to_string();
            for p in &players {
                egui::Frame::none()
                    .fill(Color32::from_rgb(0x14, 0x16, 0x1B))
                    .rounding(8.0)
                    .inner_margin(10.0)
                    .show(ui, |ui| {
                        ui.horizontal(|ui| {
                            ui.label(RichText::new(format!("P{}", p.slot + 1)).color(MINT).monospace().strong());
                            ui.label(RichText::new(&p.name).strong());
                            let kind = if p.kind == PadKind::DualShock4 { "DualShock 4" } else { "Xbox 360" };
                            ui.label(RichText::new(format!("{}  ·  {} ms  ·  {kind}", p.ip, p.rtt_ms)).color(MUTED).small());
                            ui.with_layout(egui::Layout::right_to_left(egui::Align::Center), |ui| {
                                if ui.small_button(&disc_lbl).clicked() {
                                    if let Some(s) = &self.srv {
                                        s.kick(p.slot);
                                    }
                                    if self.test_slot == Some(p.slot) {
                                        self.test_slot = None;
                                    }
                                }
                                let is_testing = self.test_slot == Some(p.slot);
                                if ui.small_button(if is_testing { self.t("收起測試", "Close Test") } else { &test_lbl }).clicked() {
                                    self.test_slot = if is_testing { None } else { Some(p.slot) };
                                }
                            });
                        });
                    });
                ui.add_space(4.0);
            }

            if let Some(slot) = self.test_slot {
                if let Some(p) = players.iter().find(|x| x.slot == slot) {
                    ui.add_space(8.0);
                    self.render_test_panel(ui, ctx, p.slot, &p.name, &p.state);
                } else {
                    self.test_slot = None;
                }
            }
        });
    }
}

impl App {
    fn trigger_pulse(&self, slot: usize, large: u8, small: u8, ms: u64) {
        if let Some(srv) = &self.srv {
            let s = srv.clone();
            s.send_test_rumble(slot, large, small);
            if ms > 0 && (large > 0 || small > 0) {
                std::thread::spawn(move || {
                    std::thread::sleep(std::time::Duration::from_millis(ms));
                    s.send_test_rumble(slot, 0, 0);
                });
            }
        }
    }

    fn render_test_panel(&mut self, ui: &mut egui::Ui, ctx: &egui::Context, slot: usize, name: &str, st: &State) {
        ctx.request_repaint_after(std::time::Duration::from_millis(50));
        egui::Frame::none()
            .fill(Color32::from_rgb(0x14, 0x16, 0x1B))
            .rounding(12.0)
            .stroke(egui::Stroke::new(1.0_f32, MINT))
            .inner_margin(14.0)
            .show(ui, |ui| {
                ui.label(
                    RichText::new(format!("{} — P{} ({})", self.t("連線與震動測試", "CONNECTION & RUMBLE TEST"), slot + 1, name))
                        .color(MINT)
                        .strong(),
                );
                ui.add_space(6.0);
                let active_btns: Vec<&str> = [
                    (buttons::A, "A"), (buttons::B, "B"), (buttons::X, "X"), (buttons::Y, "Y"),
                    (buttons::LB, "LB"), (buttons::RB, "RB"), (buttons::L3, "L3"), (buttons::R3, "R3"),
                    (buttons::START, "START"), (buttons::BACK, "BACK"), (buttons::GUIDE, "GUIDE"),
                    (buttons::DPAD_UP, "UP"), (buttons::DPAD_DOWN, "DOWN"),
                    (buttons::DPAD_LEFT, "LEFT"), (buttons::DPAD_RIGHT, "RIGHT"),
                ]
                .into_iter()
                .filter_map(|(mask, lbl)| if st.buttons & mask != 0 { Some(lbl) } else { None })
                .collect();
                let btn_text = if active_btns.is_empty() { self.t("無", "None").to_string() } else { active_btns.join(" + ") };
                ui.label(RichText::new(format!("{}: {btn_text}", self.t("目前按鍵", "Buttons"))).monospace().small());
                ui.label(
                    RichText::new(format!(
                        "LS: ({:6}, {:6})   RS: ({:6}, {:6})   LT: {:3}   RT: {:3}",
                        st.lx, st.ly, st.rx, st.ry, st.lt, st.rt
                    ))
                    .color(MUTED)
                    .monospace()
                    .small(),
                );

                ui.add_space(8.0);
                ui.label(RichText::new(self.t("PC → 手機/掌機 震動測試 (可增強無震動手把)", "PC -> Device Rumble Test")).small().strong());
                ui.horizontal(|ui| {
                    if ui.button(self.t("弱震脈衝", "Light Pulse")).clicked() {
                        self.trigger_pulse(slot, 0, 180, 500);
                    }
                    if ui.button(self.t("強震脈衝", "Heavy Pulse")).clicked() {
                        self.trigger_pulse(slot, 255, 0, 700);
                    }
                    if ui.button(self.t("雙馬達全開", "Full Rumble")).clicked() {
                        self.trigger_pulse(slot, 255, 255, 800);
                    }
                    if ui.button(self.t("停止震動", "Stop")).clicked() {
                        self.trigger_pulse(slot, 0, 0, 0);
                    }
                });
                ui.add_space(4.0);
                ui.horizontal(|ui| {
                    ui.label(RichText::new("Large:").small());
                    ui.add(egui::Slider::new(&mut self.test_large, 0..=255));
                    ui.label(RichText::new("Small:").small());
                    ui.add(egui::Slider::new(&mut self.test_small, 0..=255));
                    if ui.button(self.t("測試自訂", "Send")).clicked() {
                        self.trigger_pulse(slot, self.test_large, self.test_small, 800);
                    }
                });
            });
    }
}

fn main() -> eframe::Result {
    let args: Vec<String> = std::env::args().collect();
    let pin = args.iter().position(|a| a == "--pin").and_then(|i| args.get(i + 1)).and_then(|v| v.parse().ok()).unwrap_or(0);
    let dry = args.iter().any(|a| a == "--dry-run");
    let viewport = egui::ViewportBuilder::default().with_inner_size([660.0, 540.0]).with_min_inner_size([560.0, 440.0]);
    eframe::run_native(
        "LanPad PC Server",
        eframe::NativeOptions { viewport, ..Default::default() },
        Box::new(move |cc| {
            cc.egui_ctx.set_visuals(egui::Visuals::dark());
            load_cjk_font(&cc.egui_ctx);
            Ok(Box::new(App::new(pin, dry)))
        }),
    )
}
