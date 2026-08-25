package com.example.springCaching.controller;

import com.example.springCaching.dto.StudentRequest;
import com.example.springCaching.dto.StudentResponse;
import com.example.springCaching.service.StudentServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/students")
public class StudentController {

    private final StudentServiceImpl studentService;

    // READ ALL
    @GetMapping
    public ResponseEntity<List<StudentResponse>> getStudent() {
        List<StudentResponse> studentResponse = studentService.getAllStudentsList();
        return new ResponseEntity<>(studentResponse, HttpStatus.OK);
    }

    // READ BY ID
    @GetMapping("/{id}")
    public ResponseEntity<StudentResponse> getStudentByID(@PathVariable Integer id) {
        StudentResponse studentResponse = studentService.getStudentByID(id);
        return ResponseEntity.ok(studentResponse);
    }

    // CREATE
    @PostMapping
    public ResponseEntity<StudentResponse> createStudent(@RequestBody StudentRequest studentRequest) {
        StudentResponse createdStudent = studentService.createStudent(studentRequest);
        return new ResponseEntity<>(createdStudent, HttpStatus.CREATED);
    }

    // UPDATE
    @PutMapping("/{id}")
    public ResponseEntity<StudentResponse> updateStudent(@PathVariable Integer id, @RequestBody StudentRequest studentRequest) {
        StudentResponse updatedStudent = studentService.updateStudent(id, studentRequest);
        return ResponseEntity.ok(updatedStudent);
    }

    // DELETE
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteStudent(@PathVariable Integer id) {
        studentService.deleteStudent(id);
        return ResponseEntity.noContent().build();
    }
}
