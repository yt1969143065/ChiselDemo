package insDecode

import chisel3._
import chisel3.util._
import _root_.circt.stage.ChiselStage

/**
 * RV32I 基础整数指令集译码器
 *
 * 支持完整 40 条 RV32I 指令：
 * - U 型：LUI, AUIPC
 * - 跳转：JAL, JALR
 * - 分支：BEQ, BNE, BLT, BGE, BLTU, BGEU
 * - 访存：LB, LH, LW, LBU, LHU, SB, SH, SW
 * - 立即数运算：ADDI, SLTI, SLTIU, XORI, ORI, ANDI, SLLI, SRLI, SRAI
 * - 寄存器运算：ADD, SUB, SLL, SLT, SLTU, XOR, SRL, SRA, OR, AND
 * - 系统指令：FENCE, ECALL, EBREAK
 */
class RV32IDecoder extends Module {
  val io = IO(new Bundle {
    val inst = Input(UInt(32.W))
    val out  = Output(new DecodeBundle)
  })

  import RV32IPatterns._

  private val Y = true.B
  private val N = false.B

  // 控制信号真值表列顺序：
  // List(valid, instType, aluOp, src1Sel, src2Sel, branchType, memOp, memWidth, rfWen, wbSel, sysOp)
  private val defaultSignals: List[UInt] = List(
    N, InstType.R, AluOp.ADD, Src1Sel.RS1, Src2Sel.RS2,
    BranchType.NONE, MemOp.NONE, MemWidth.W, N, WbSel.ALU, SysOp.NONE
  )

  private val decodeTable: Array[(BitPat, List[UInt])] = Array(
    // U-type
    LUI    -> List(Y, InstType.U, AluOp.COPY_B, Src1Sel.ZERO, Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    AUIPC  -> List(Y, InstType.U, AluOp.ADD,    Src1Sel.PC,   Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),

    // Jump
    JAL    -> List(Y, InstType.J, AluOp.ADD,    Src1Sel.PC,   Src2Sel.IMM, BranchType.JAL,  MemOp.NONE,  MemWidth.W,  Y, WbSel.PC4, SysOp.NONE),
    JALR   -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.JALR, MemOp.NONE,  MemWidth.W,  Y, WbSel.PC4, SysOp.NONE),

    // Branch (B-type)
    BEQ    -> List(Y, InstType.B, AluOp.SUB,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.BEQ,  MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.NONE),
    BNE    -> List(Y, InstType.B, AluOp.SUB,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.BNE,  MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.NONE),
    BLT    -> List(Y, InstType.B, AluOp.SLT,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.BLT,  MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.NONE),
    BGE    -> List(Y, InstType.B, AluOp.SLT,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.BGE,  MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.NONE),
    BLTU   -> List(Y, InstType.B, AluOp.SLTU,   Src1Sel.RS1,  Src2Sel.RS2, BranchType.BLTU, MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.NONE),
    BGEU   -> List(Y, InstType.B, AluOp.SLTU,   Src1Sel.RS1,  Src2Sel.RS2, BranchType.BGEU, MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.NONE),

    // Load (I-type)
    LB     -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.LOAD,  MemWidth.B,  Y, WbSel.MEM, SysOp.NONE),
    LH     -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.LOAD,  MemWidth.H,  Y, WbSel.MEM, SysOp.NONE),
    LW     -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.LOAD,  MemWidth.W,  Y, WbSel.MEM, SysOp.NONE),
    LBU    -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.LOAD,  MemWidth.BU, Y, WbSel.MEM, SysOp.NONE),
    LHU    -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.LOAD,  MemWidth.HU, Y, WbSel.MEM, SysOp.NONE),

    // Store (S-type)
    SB     -> List(Y, InstType.S, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.STORE, MemWidth.B,  N, WbSel.ALU, SysOp.NONE),
    SH     -> List(Y, InstType.S, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.STORE, MemWidth.H,  N, WbSel.ALU, SysOp.NONE),
    SW     -> List(Y, InstType.S, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.STORE, MemWidth.W,  N, WbSel.ALU, SysOp.NONE),

    // OP-IMM (I-type)
    ADDI   -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SLTI   -> List(Y, InstType.I, AluOp.SLT,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SLTIU  -> List(Y, InstType.I, AluOp.SLTU,   Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    XORI   -> List(Y, InstType.I, AluOp.XOR,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    ORI    -> List(Y, InstType.I, AluOp.OR,     Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    ANDI   -> List(Y, InstType.I, AluOp.AND,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SLLI   -> List(Y, InstType.I, AluOp.SLL,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SRLI   -> List(Y, InstType.I, AluOp.SRL,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SRAI   -> List(Y, InstType.I, AluOp.SRA,    Src1Sel.RS1,  Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),

    // OP (R-type)
    ADD    -> List(Y, InstType.R, AluOp.ADD,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SUB    -> List(Y, InstType.R, AluOp.SUB,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SLL    -> List(Y, InstType.R, AluOp.SLL,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SLT    -> List(Y, InstType.R, AluOp.SLT,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SLTU   -> List(Y, InstType.R, AluOp.SLTU,   Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    XOR    -> List(Y, InstType.R, AluOp.XOR,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SRL    -> List(Y, InstType.R, AluOp.SRL,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    SRA    -> List(Y, InstType.R, AluOp.SRA,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    OR     -> List(Y, InstType.R, AluOp.OR,     Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),
    AND    -> List(Y, InstType.R, AluOp.AND,    Src1Sel.RS1,  Src2Sel.RS2, BranchType.NONE, MemOp.NONE,  MemWidth.W,  Y, WbSel.ALU, SysOp.NONE),

    // MISC-MEM & SYSTEM
    FENCE  -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.ZERO, Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.FENCE),
    ECALL  -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.ZERO, Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.ECALL),
    EBREAK -> List(Y, InstType.I, AluOp.ADD,    Src1Sel.ZERO, Src2Sel.IMM, BranchType.NONE, MemOp.NONE,  MemWidth.W,  N, WbSel.ALU, SysOp.EBREAK)
  )

  val rawRfWen = Wire(Bool())
  val ctrlPorts: Seq[UInt] = Seq(
    io.out.valid, io.out.instType, io.out.aluOp, io.out.src1Sel, io.out.src2Sel,
    io.out.branchType, io.out.memOp, io.out.memWidth, rawRfWen, io.out.wbSel, io.out.sysOp
  )
  (ctrlPorts zip ListLookup(io.inst, defaultSignals, decodeTable)).foreach {
    case (dst: Bool, src) => dst := src.asBool
    case (dst, src)       => dst := src
  }

  io.out.rs1   := io.inst(19, 15)
  io.out.rs2   := io.inst(24, 20)
  io.out.rd    := io.inst(11, 7)
  io.out.rfWen := rawRfWen && (io.out.rd =/= 0.U) // x0 恒为 0，屏蔽写使能
  io.out.imm   := MuxLookup(io.out.instType, 0.U(32.W))(Seq(
    InstType.I -> Cat(Fill(20, io.inst(31)), io.inst(31, 20)),
    InstType.S -> Cat(Fill(20, io.inst(31)), io.inst(31, 25), io.inst(11, 7)),
    InstType.B -> Cat(Fill(20, io.inst(31)), io.inst(7), io.inst(30, 25), io.inst(11, 8), 0.U(1.W)),
    InstType.U -> Cat(io.inst(31, 12), 0.U(12.W)),
    InstType.J -> Cat(Fill(12, io.inst(31)), io.inst(19, 12), io.inst(20), io.inst(30, 21), 0.U(1.W))
  ))
}

object RV32IDecoder extends App {
  ChiselStage.emitSystemVerilogFile(
    new RV32IDecoder,
    args = Array("--target-dir", "gen") ++ args,
    firtoolOpts = Array(
      "-disable-all-randomization",
      "-strip-debug-info",
      "-default-layer-specialization=enable"
    )
  )
}
