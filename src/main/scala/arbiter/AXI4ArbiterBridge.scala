package arbiter

import chisel3._
import chisel3.util._
import _root_.circt.stage.ChiselStage

/**
 * N-to-1（默认 2-to-1）AXI4 仲裁桥
 *
 * 设计要点：
 * 1. 读通道（AR/R）与写通道（AW/W/B）完全独立并行工作。
 * 2. 输出端口 ID 位宽扩展 log2Ceil(nMasters) 位，高位记录主设备编号，
 *    支持多笔在途事务（outstanding）及下游乱序响应（out-of-order R/B）。
 * 3. 写通道采用 Grant 锁定机制保证单个写突发的 W 数据连续传输不交织，
 *    同时允许 AW 与 W 任意先后或同拍握手（符合 AMBA AXI4 A3.3.1 依赖规范，无死锁）。
 */
class AXI4ArbiterBridge(
  val inParams: AXI4Params = AXI4Params(),
  val nMasters: Int        = 2,
  val useRR:    Boolean    = true
) extends Module {
  require(nMasters >= 2, "nMasters must be >= 2")

  val masterIdBits: Int        = log2Ceil(nMasters)
  val outParams:    AXI4Params = inParams.copy(idBits = inParams.idBits + masterIdBits)

  val io = IO(new Bundle {
    val in  = Vec(nMasters, Flipped(new AXI4Bundle(inParams)))
    val out = new AXI4Bundle(outParams)
  })

  private def makeArbiterIO[T <: Data](gen: T): ArbiterIO[T] = {
    if (useRR) Module(new RRArbiter(gen, nMasters)).io
    else Module(new Arbiter(gen, nMasters)).io
  }

  // ===========================================================================
  // 1. 读地址通道（AR）：使用 Arbiter 仲裁，并在 ID 高位拼接主设备编号
  // ===========================================================================
  val arArb = makeArbiterIO(new AXI4BundleAR(inParams))
  for (i <- 0 until nMasters) {
    arArb.in(i) <> io.in(i).ar
  }

  io.out.ar <> arArb.out
  io.out.ar.bits.id := Cat(arArb.chosen, arArb.out.bits.id)

  // ===========================================================================
  // 2. 读数据通道（R）：根据 ID 高位路由回对应主设备，并剥离高位编号
  // ===========================================================================
  val rSel = io.out.r.bits.id(outParams.idBits - 1, inParams.idBits)
  for (i <- 0 until nMasters) {
    io.in(i).r.valid   := io.out.r.valid && (rSel === i.U)
    io.in(i).r.bits    := io.out.r.bits
    io.in(i).r.bits.id := io.out.r.bits.id(inParams.idBits - 1, 0)
  }
  io.out.r.ready := VecInit(io.in.map(_.r.ready))(rSel)

  // ===========================================================================
  // 3. 写地址 & 写数据通道（AW + W）：
  //    通过 Arbiter 选中主设备后锁定，直到该笔事务的 AW 与最后一个 W 拍均完成
  // ===========================================================================
  val awArb = makeArbiterIO(UInt(0.W))
  for (i <- 0 until nMasters) {
    awArb.in(i).valid := io.in(i).aw.valid
    awArb.in(i).bits  := 0.U
  }

  val wBusy  = RegInit(false.B)
  val wGrant = RegInit(0.U(masterIdBits.W))
  val awDone = RegInit(false.B)
  val wDone  = RegInit(false.B)

  // 仅在空闲时消耗一次仲裁授权，确保 RRArbiter 公平轮询
  awArb.out.ready := !wBusy

  val awFire    = io.out.aw.fire
  val wLastFire = io.out.w.fire && io.out.w.bits.last

  when(!wBusy) {
    when(awArb.out.valid) {
      wBusy  := true.B
      wGrant := awArb.chosen
      awDone := false.B
      wDone  := false.B
    }
  }.otherwise {
    val nextAwDone = awDone || awFire
    val nextWDone  = wDone || wLastFire
    awDone := nextAwDone
    wDone  := nextWDone
    when(nextAwDone && nextWDone) {
      wBusy  := false.B
      awDone := false.B
      wDone  := false.B
    }
  }

  // AW 多路选择与路由
  val selectedAW = VecInit(io.in.map(_.aw.bits))(wGrant)
  val selectedAWValid = VecInit(io.in.map(_.aw.valid))(wGrant)

  io.out.aw.valid   := wBusy && !awDone && selectedAWValid
  io.out.aw.bits    := selectedAW
  io.out.aw.bits.id := Cat(wGrant, selectedAW.id)

  for (i <- 0 until nMasters) {
    io.in(i).aw.ready := wBusy && !awDone && (wGrant === i.U) && io.out.aw.ready
  }

  // W 多路选择与路由
  val selectedW      = VecInit(io.in.map(_.w.bits))(wGrant)
  val selectedWValid = VecInit(io.in.map(_.w.valid))(wGrant)

  io.out.w.valid := wBusy && !wDone && selectedWValid
  io.out.w.bits  := selectedW

  for (i <- 0 until nMasters) {
    io.in(i).w.ready := wBusy && !wDone && (wGrant === i.U) && io.out.w.ready
  }

  // ===========================================================================
  // 4. 写响应通道（B）：根据 ID 高位路由回对应主设备，并剥离高位编号
  // ===========================================================================
  val bSel = io.out.b.bits.id(outParams.idBits - 1, inParams.idBits)
  for (i <- 0 until nMasters) {
    io.in(i).b.valid   := io.out.b.valid && (bSel === i.U)
    io.in(i).b.bits    := io.out.b.bits
    io.in(i).b.bits.id := io.out.b.bits.id(inParams.idBits - 1, 0)
  }
  io.out.b.ready := VecInit(io.in.map(_.b.ready))(bSel)
}

object AXI4ArbiterBridge extends App {
  ChiselStage.emitSystemVerilogFile(
    new AXI4ArbiterBridge(
      inParams = AXI4Params(addrBits = 32, dataBits = 64, idBits = 4),
      nMasters = 2,
      useRR    = true
    ),
    args = Array("--target-dir", "gen") ++ args,
    firtoolOpts = Array(
      "-disable-all-randomization",
      "-strip-debug-info",
      "-default-layer-specialization=enable"
    )
  )
}
