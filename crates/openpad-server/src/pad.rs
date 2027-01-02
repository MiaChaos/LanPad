//! Virtual pad backends: ViGEm (Windows) or a no-op "dry run" for testing.
use openpad_protocol::{PadKind, State, TouchpadState};

pub trait Pad: Send {
    fn update(&mut self, s: &State);
    fn update_ex(&mut self, s: &State, _touch: &TouchpadState) {
        self.update(s);
    }
}

/// Creates pads. `on_rumble(large, small)` is called from a driver thread.
pub trait Backend: Send + Sync {
    fn create(&self, kind: PadKind, on_rumble: Box<dyn Fn(u8, u8) + Send>) -> Result<Box<dyn Pad>, String>;
}

pub struct DryRun;
struct NullPad;
impl Pad for NullPad {
    fn update(&mut self, _: &State) {}
}
impl Backend for DryRun {
    fn create(&self, _: PadKind, _: Box<dyn Fn(u8, u8) + Send>) -> Result<Box<dyn Pad>, String> {
        Ok(Box::new(NullPad))
    }
}

#[cfg(windows)]
pub mod vigem {
    use super::*;
    use vigem_client::{Client, DS4ReportEx, DS4Touch, DualShock4Wired, TargetId, XButtons, XGamepad, Xbox360Wired};

    pub struct ViGEm(Client);
    impl ViGEm {
        pub fn connect() -> Result<Self, String> {
            Client::connect().map(ViGEm).map_err(|e| format!("{e:?}"))
        }
    }
    struct XPad(Xbox360Wired<Client>);
    impl Pad for XPad {
        fn update(&mut self, s: &State) {
            let g = XGamepad {
                buttons: XButtons(s.buttons),
                left_trigger: s.lt,
                right_trigger: s.rt,
                thumb_lx: s.lx,
                thumb_ly: s.ly,
                thumb_rx: s.rx,
                thumb_ry: s.ry,
            };
            let _ = self.0.update(&g);
        }
    }
    struct Ds4Pad {
        dev: DualShock4Wired<Client>,
        packet_counter: u8,
        track_l: u8,
        track_r: u8,
        prev_l: bool,
        prev_r: bool,
    }

    impl Ds4Pad {
        fn new(dev: DualShock4Wired<Client>) -> Self {
            Self { dev, packet_counter: 0, track_l: 0, track_r: 0, prev_l: false, prev_r: false }
        }
    }

    impl Pad for Ds4Pad {
        fn update(&mut self, s: &State) {
            self.update_ex(s, &TouchpadState::default());
        }

        fn update_ex(&mut self, s: &State, touch: &TouchpadState) {
            use openpad_protocol::buttons as b;
            let axis = |v: i16| ((v as i32 + 32768) >> 8) as u8;
            let has = |m: u16| s.buttons & m != 0;
            let (u, d, l, r) = (has(b::DPAD_UP), has(b::DPAD_DOWN), has(b::DPAD_LEFT), has(b::DPAD_RIGHT));
            let hat: u16 = match (u, d, l, r) {
                (true, _, false, false) => 0, (true, _, _, true) => 1, (false, false, _, true) => 2, (_, true, _, true) => 3,
                (_, true, false, false) => 4, (_, true, true, _) => 5, (false, false, true, _) => 6, (true, _, true, _) => 7, _ => 8,
            };
            let mut btn = hat;
            for (m, bit) in [(b::X, 0x10), (b::A, 0x20), (b::B, 0x40), (b::Y, 0x80), (b::LB, 0x100), (b::RB, 0x200),
                             (b::BACK, 0x1000), (b::START, 0x2000), (b::L3, 0x4000), (b::R3, 0x8000)] {
                if has(m) { btn |= bit; }
            }
            if s.lt > 200 { btn |= 0x400; }
            if s.rt > 200 { btn |= 0x800; }

            let l_down = touch.left_down();
            let r_down = touch.right_down();
            // DS4 single-finger touch must always be in slot 1 (touch_data1).
            // Only use slot 2 (touch_data2) when BOTH pads are touched simultaneously.
            let (f1_down, f1_x, f1_y, f2_down, f2_x, f2_y) = match (l_down, r_down) {
                (true, true) => (true, touch.lx.min(959), touch.ly.min(942), true, touch.rx.clamp(960, 1919), touch.ry.min(942)),
                (true, false) => (true, touch.lx.min(959), touch.ly.min(942), false, 0, 0),
                (false, true) => (true, touch.rx.clamp(960, 1919), touch.ry.min(942), false, 0, 0),
                (false, false) => (false, touch.lx.min(959), touch.ly.min(942), false, 0, 0),
            };
            if f1_down && !self.prev_l { self.track_l = (self.track_l + 1) & 0x7F; }
            if f2_down && !self.prev_r { self.track_r = (self.track_r + 1) & 0x7F; }
            self.prev_l = f1_down;
            self.prev_r = f2_down;
            self.packet_counter = self.packet_counter.wrapping_add(1);

            let tp_click = if touch.left_click() || touch.right_click() { 0x02 } else { 0x00 };
            let special = (has(b::GUIDE) as u8) | tp_click;

            let cur_touch = DS4Touch {
                packet_counter: self.packet_counter,
                is_up_tracking_num1: if f1_down { self.track_l } else { 0x80 | self.track_l },
                touch_data1: DS4Touch::encode_xy(f1_x, f1_y),
                is_up_tracking_num2: if f2_down { self.track_r } else { 0x80 | self.track_r },
                touch_data2: DS4Touch::encode_xy(f2_x, f2_y),
            };

            let rep = DS4ReportEx {
                thumb_lx: axis(s.lx),
                thumb_ly: 255 - axis(s.ly),
                thumb_rx: axis(s.rx),
                thumb_ry: 255 - axis(s.ry),
                buttons: btn,
                special,
                trigger_l: s.lt,
                trigger_r: s.rt,
                touch_packets_n: if l_down || r_down || tp_click != 0 { 1 } else { 0 },
                current_touch: cur_touch,
                ..Default::default()
            };
            let _ = self.dev.update_ex(&rep);
        }
    }

    impl Backend for ViGEm {
        fn create(&self, kind: PadKind, on_rumble: Box<dyn Fn(u8, u8) + Send>) -> Result<Box<dyn Pad>, String> {
            if kind == PadKind::DualShock4 {
                let c = self.0.try_clone().map_err(|e| format!("{e:?}"))?;
                let mut t = DualShock4Wired::new(c, TargetId::DUALSHOCK4_WIRED);
                t.plugin().map_err(|e| format!("{e:?}"))?;
                t.wait_ready().map_err(|e| format!("{e:?}"))?;
                let _ = on_rumble; // vigem-client has no DS4 rumble notification yet
                return Ok(Box::new(Ds4Pad::new(t)));
            }
            let c = self.0.try_clone().map_err(|e| format!("{e:?}"))?;
            let mut t = Xbox360Wired::new(c, TargetId::XBOX360_WIRED);
            t.plugin().map_err(|e| format!("{e:?}"))?;
            t.wait_ready().map_err(|e| format!("{e:?}"))?;
            if let Ok(n) = t.request_notification() {
                // Thread ends by itself when the target is dropped.
                n.spawn_thread(move |_, d| on_rumble(d.large_motor, d.small_motor));
            }
            Ok(Box::new(XPad(t)))
        }
    }
}

#[cfg(all(test, windows))]
mod tests {
    #[test]
    fn ds4_report_ex_size() {
        assert_eq!(std::mem::size_of::<vigem_client::DS4ReportEx>(), 63);
    }
}
