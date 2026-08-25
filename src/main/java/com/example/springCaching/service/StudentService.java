package com.example.springCaching.service;

import com.example.springCaching.dto.StudentRequest;
import com.example.springCaching.dto.StudentResponse;

import java.util.List;

public interface StudentService {
    List<StudentResponse> getAllStudentsList();

    StudentResponse getStudentByID(Integer id);

    StudentResponse createStudent(StudentRequest studentRequest);

    StudentResponse updateStudent(Integer id, StudentRequest studentRequest);

    void deleteStudent(Integer id);
}
